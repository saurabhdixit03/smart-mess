package com.smartmess.backend.service.impl;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import com.smartmess.backend.config.AppSumoProperties;
import com.smartmess.backend.entity.AppSumoOAuthState;
import com.smartmess.backend.entity.Mess;
import com.smartmess.backend.entity.MessOwner;
import com.smartmess.backend.enums.AppSumoOAuthFlowStatus;
import com.smartmess.backend.exception.BusinessException;
import com.smartmess.backend.repository.AppSumoOAuthStateRepository;
import com.smartmess.backend.repository.MessOwnerRepository;
import com.smartmess.backend.service.AppSumoLicenseKeyCipher;
import com.smartmess.backend.service.AppSumoOAuthService.AppSumoLinkStart;
import com.smartmess.backend.service.AppSumoOAuthService.AppSumoStagedLicense;
import com.smartmess.backend.service.AppSumoOAuthStateService;

/**
 * Unit coverage for the state transitions of the AppSumo OAuth
 * account linking flow.
 *
 * <p>The service is exercised with mocked collaborators, so these
 * tests cover the transitions, the expiry and the clearing of the
 * staged material. The locking behaviour is covered by the MySQL
 * integration test.
 */
@ExtendWith(MockitoExtension.class)
class AppSumoOAuthStateServiceImplTest {

    private static final Instant NOW =
            Instant.parse("2026-12-14T10:00:00Z");

    private static final Long OWNER_ID = 11L;
    private static final Long MESS_ID = 22L;
    private static final Long STATE_ID = 33L;
    private static final String LICENSE_KEY =
            "d8bfa201-d8c0-4bc8-a27c-b1c12efa4a5a";

    @Mock
    private AppSumoOAuthStateRepository stateRepository;

    @Mock
    private MessOwnerRepository messOwnerRepository;

    @Mock
    private AppSumoLicenseKeyCipher cipher;

    private AppSumoOAuthStateService service;

    @BeforeEach
    void setUp() {

        AppSumoProperties properties = new AppSumoProperties();

        properties.setEnabled(true);
        properties.setRedirectUri(
                "https://api.smartmess.app/api/appsumo/oauth/callback"
        );
        properties.setOauthStateExpirationMinutes(15);

        service = new AppSumoOAuthStateServiceImpl(
                stateRepository,
                messOwnerRepository,
                cipher,
                properties,
                Clock.fixed(NOW, ZoneId.of("Asia/Kolkata"))
        );
    }

    @Test
    void startingAFlowIssuesAHighEntropyTicketThatIsOnlyStoredHashed() {

        when(messOwnerRepository.findByIdForUpdate(OWNER_ID))
                .thenReturn(Optional.of(owner()));
        when(stateRepository.findByMessOwner_MessOwnerIdAndFlowStatus(
                eq(OWNER_ID), any()))
                .thenReturn(List.of());
        when(cipher.stateHash(anyString())).thenReturn("a-state-hash");

        AppSumoLinkStart start = service.start(OWNER_ID);

        assertNotNull(start.ticket());
        assertTrue(
                start.ticket().length() >= 40,
                "The ticket must carry at least 256 bits of encoded "
                        + "entropy."
        );

        ArgumentCaptor<AppSumoOAuthState> captor =
                ArgumentCaptor.forClass(AppSumoOAuthState.class);

        verify(stateRepository).save(captor.capture());

        assertEquals(
                AppSumoOAuthFlowStatus.PENDING,
                captor.getValue().getFlowStatus(),
                "A new flow must start as PENDING."
        );

        assertEquals(
                "a-state-hash",
                captor.getValue().getStateHash(),
                "Only the hash of the ticket may be stored."
        );

        assertNull(
                captor.getValue().getLicenseKeyCiphertext(),
                "Nothing may be staged before the callback."
        );
    }

    @Test
    void startingAFlowSupersedesTheEarlierActionableFlowOfTheOwner() {

        AppSumoOAuthState earlier =
                state(AppSumoOAuthFlowStatus.STAGED);

        when(messOwnerRepository.findByIdForUpdate(OWNER_ID))
                .thenReturn(Optional.of(owner()));
        when(stateRepository.findByMessOwner_MessOwnerIdAndFlowStatus(
                eq(OWNER_ID),
                eq(AppSumoOAuthFlowStatus.PENDING)))
                .thenReturn(List.of());
        when(stateRepository.findByMessOwner_MessOwnerIdAndFlowStatus(
                eq(OWNER_ID),
                eq(AppSumoOAuthFlowStatus.STAGED)))
                .thenReturn(List.of(earlier));
        when(cipher.stateHash(anyString())).thenReturn("a-state-hash");

        service.start(OWNER_ID);

        assertEquals(
                AppSumoOAuthFlowStatus.SUPERSEDED,
                earlier.getFlowStatus(),
                "An earlier actionable flow must be superseded."
        );

        assertNull(
                earlier.getLicenseKeyLookupHash(),
                "The staged lookup hash of a superseded flow must be "
                        + "cleared, so that it cannot block a later "
                        + "attempt."
        );

        assertNull(
                earlier.getLicenseKeyCiphertext(),
                "The staged licence of a superseded flow must be "
                        + "cleared."
        );
    }

    @Test
    void stagingEncryptsTheLicenceAndNeverLinksIt() {

        AppSumoOAuthState state =
                state(AppSumoOAuthFlowStatus.PENDING);

        when(cipher.stateHash("a-ticket")).thenReturn("a-state-hash");
        when(cipher.encrypt(LICENSE_KEY))
                .thenReturn("ciphertext".getBytes());
        when(cipher.lookupHash(LICENSE_KEY)).thenReturn("a-lookup-hash");

        when(stateRepository.findByStateHash("a-state-hash"))
                .thenReturn(Optional.of(state));

        when(messOwnerRepository.findByIdForUpdate(OWNER_ID))
                .thenReturn(Optional.of(owner()));

        when(stateRepository.findByStateHashForUpdate("a-state-hash"))
                .thenReturn(Optional.of(state));

        when(stateRepository.findByMessOwner_MessOwnerIdAndFlowStatus(
                eq(OWNER_ID), any()))
                .thenReturn(List.of());

        when(messOwnerRepository.findByIdForUpdate(OWNER_ID))
                .thenReturn(Optional.of(owner()));

        AppSumoStagedLicense staged = service.stage(
                "a-ticket",
                LICENSE_KEY,
                "active",
                2
        );

        assertEquals(
                AppSumoOAuthFlowStatus.STAGED,
                state.getFlowStatus(),
                "The flow must be staged."
        );

        assertNotNull(
                state.getLicenseKeyCiphertext(),
                "The staged licence must be held encrypted."
        );

        assertEquals(
                "a-lookup-hash",
                state.getLicenseKeyLookupHash(),
                "The staged lookup hash must be recorded."
        );

        assertEquals(
                "active",
                state.getStagedLicenseStatus(),
                "The status AppSumo reported must be recorded."
        );

        assertEquals(
                Integer.valueOf(2),
                state.getStagedLicenseTier(),
                "The tier must be recorded."
        );

        assertEquals(
                STATE_ID,
                staged.stateId(),
                "The staged flow must be identified."
        );

        assertFalse(
                staged.maskedKey().contains(LICENSE_KEY),
                "The complete license key must never reach the client."
        );
    }

    @Test
    void aDuplicateCallbackKeepsTheStagedLicenceUnchanged() {

        AppSumoOAuthState state =
                state(AppSumoOAuthFlowStatus.STAGED);

        when(cipher.stateHash("a-ticket")).thenReturn("a-state-hash");

        when(stateRepository.findByStateHash("a-state-hash"))
                .thenReturn(Optional.of(state));

        when(messOwnerRepository.findByIdForUpdate(OWNER_ID))
                .thenReturn(Optional.of(owner()));

        when(stateRepository.findByStateHashForUpdate("a-state-hash"))
                .thenReturn(Optional.of(state));

        service.stage("a-ticket", LICENSE_KEY, "active", 2);

        verify(cipher, org.mockito.Mockito.never())
                .encrypt(anyString());
    }

    @Test
    void aCallbackForASupersededFlowIsRejected() {

        AppSumoOAuthState state =
                state(AppSumoOAuthFlowStatus.SUPERSEDED);

        when(cipher.stateHash("a-ticket")).thenReturn("a-state-hash");

        when(stateRepository.findByStateHash("a-state-hash"))
                .thenReturn(Optional.of(state));

        when(messOwnerRepository.findByIdForUpdate(OWNER_ID))
                .thenReturn(Optional.of(owner()));

        when(stateRepository.findByStateHashForUpdate("a-state-hash"))
                .thenReturn(Optional.of(state));

        assertThrows(
                BusinessException.class,
                () -> service.stage("a-ticket", LICENSE_KEY, "active", 2)
        );
    }

    @Test
    void aCallbackForAnExpiredFlowIsRejected() {

        AppSumoOAuthState state =
                state(AppSumoOAuthFlowStatus.PENDING);

        state.setExpiresAt(now().minusMinutes(1));

        when(cipher.stateHash("a-ticket")).thenReturn("a-state-hash");

        when(stateRepository.findByStateHash("a-state-hash"))
                .thenReturn(Optional.of(state));

        when(messOwnerRepository.findByIdForUpdate(OWNER_ID))
                .thenReturn(Optional.of(owner()));

        when(stateRepository.findByStateHashForUpdate("a-state-hash"))
                .thenReturn(Optional.of(state));

        assertThrows(
                BusinessException.class,
                () -> service.stage("a-ticket", LICENSE_KEY, "active", 2)
        );
    }

    @Test
    void confirmingAFlowClearsItsStagedMaterial() {

        AppSumoOAuthState state =
                state(AppSumoOAuthFlowStatus.STAGED);

        state.setLicenseKeyCiphertext("ciphertext".getBytes());
        state.setLicenseKeyLookupHash("a-lookup-hash");

        when(stateRepository.findByIdForUpdate(STATE_ID))
                .thenReturn(Optional.of(state));

        service.confirmInCurrentTransaction(STATE_ID);

        assertEquals(
                AppSumoOAuthFlowStatus.CONFIRMED,
                state.getFlowStatus(),
                "The flow must be confirmed."
        );

        assertNull(
                state.getLicenseKeyCiphertext(),
                "The staged licence must be cleared once it is linked."
        );

        assertNull(
                state.getLicenseKeyLookupHash(),
                "The staged lookup hash must be cleared once the flow "
                        + "is confirmed."
        );

        assertNotNull(
                state.getConsumedAt(),
                "The flow must record when it was consumed."
        );
    }

    @Test
    void theExpirySweepClearsTheStagedMaterialOfExpiredFlows() {

        AppSumoOAuthState expired =
                state(AppSumoOAuthFlowStatus.STAGED);

        expired.setExpiresAt(now().minusMinutes(1));
        expired.setLicenseKeyCiphertext("ciphertext".getBytes());
        expired.setLicenseKeyLookupHash("a-lookup-hash");

        when(stateRepository.findByFlowStatusAndExpiresAtBefore(
                eq(AppSumoOAuthFlowStatus.STAGED),
                any()))
                .thenReturn(List.of(expired));

        int cleared = service.clearExpiredStagedFlows();

        assertEquals(1, cleared);

        assertEquals(
                AppSumoOAuthFlowStatus.EXPIRED,
                expired.getFlowStatus(),
                "An expired flow must be marked as expired, never as "
                        + "confirmed."
        );

        assertNull(
                expired.getLicenseKeyCiphertext(),
                "The staged licence of an expired flow must be cleared."
        );

        assertNull(
                expired.getLicenseKeyLookupHash(),
                "The staged lookup hash of an expired flow must be "
                        + "cleared."
        );
    }

    @Test
    void theExpirySweepLeavesALiveFlowAlone() {

        when(stateRepository.findByFlowStatusAndExpiresAtBefore(
                eq(AppSumoOAuthFlowStatus.STAGED),
                any()))
                .thenReturn(List.of());

        assertEquals(0, service.clearExpiredStagedFlows());
    }

    private LocalDateTime now() {
        return LocalDateTime.ofInstant(
                NOW,
                ZoneId.of("Asia/Kolkata")
        );
    }

    private MessOwner owner() {

        Mess mess = new Mess();
        mess.setMessId(MESS_ID);
        mess.setMessName("A mess");
        mess.setRegistrationCode("code");

        MessOwner owner = new MessOwner();
        owner.setMessOwnerId(OWNER_ID);
        owner.setFullName("An owner");
        owner.setMess(mess);
        owner.setEmail("owner@example.com");

        return owner;
    }

    private AppSumoOAuthState state(AppSumoOAuthFlowStatus status) {

        AppSumoOAuthState state = new AppSumoOAuthState();

        state.setAppSumoOAuthStateId(STATE_ID);
        state.setFlowStatus(status);
        state.setStateHash("a-state-hash");
        state.setMessOwner(owner());
        state.setExpiresAt(now().plusMinutes(15));

        return state;
    }
}
