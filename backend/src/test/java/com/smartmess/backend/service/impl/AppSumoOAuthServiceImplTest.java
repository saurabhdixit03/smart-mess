package com.smartmess.backend.service.impl;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import com.smartmess.backend.config.AppSumoProperties;
import com.smartmess.backend.entity.AppSumoOAuthState;
import com.smartmess.backend.entity.Mess;
import com.smartmess.backend.entity.MessOwner;
import com.smartmess.backend.enums.AppSumoOAuthFlowStatus;
import com.smartmess.backend.exception.AppSumoApiException;
import com.smartmess.backend.exception.BusinessException;
import com.smartmess.backend.repository.AppSumoOAuthStateRepository;
import com.smartmess.backend.repository.MessOwnerRepository;
import com.smartmess.backend.security.CustomerSecurity;
import com.smartmess.backend.service.AppSumoApiClient;
import com.smartmess.backend.service.AppSumoLicenseKeyCipher;
import com.smartmess.backend.service.AppSumoLicenseLinkService;
import com.smartmess.backend.service.AppSumoOAuthService;
import com.smartmess.backend.service.AppSumoOAuthService.AppSumoLinkStart;
import com.smartmess.backend.service.AppSumoOAuthService.AppSumoLinkedLicense;
import com.smartmess.backend.service.AppSumoOAuthService.AppSumoStagedLicense;
import com.smartmess.backend.service.AppSumoOAuthStateService;

/**
 * Unit coverage for the orchestration of the AppSumo OAuth account
 * linking flow.
 *
 * <p>The service orchestrates the flow and owns the calls to
 * AppSumo. The state transitions themselves are covered by
 * {@link AppSumoOAuthStateServiceImplTest}, and the locking
 * behaviour is covered by the MySQL integration test.
 */
@ExtendWith(MockitoExtension.class)
class AppSumoOAuthServiceImplTest {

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

    @Mock
    private AppSumoApiClient apiClient;

    @Mock
    private AppSumoLicenseLinkService linkService;

    @Mock
    private AppSumoOAuthStateService stateService;

    @Mock
    private CustomerSecurity customerSecurity;

    private AppSumoOAuthService service;

    @BeforeEach
    void setUp() {

        AppSumoProperties properties = new AppSumoProperties();

        properties.setEnabled(true);
        properties.setRedirectUri(
                "https://api.smartmess.app/api/appsumo/oauth/callback"
        );
        properties.setOauthStateExpirationMinutes(15);

        service = new AppSumoOAuthServiceImpl(
                stateRepository,
                messOwnerRepository,
                cipher,
                apiClient,
                linkService,
                stateService,
                customerSecurity,
                properties,
                Clock.fixed(NOW, ZoneId.of("Asia/Kolkata"))
        );
    }

    @Test
    void startingALinkDelegatesToTheStateService() {

        when(customerSecurity.getCurrentUserId()).thenReturn(OWNER_ID);

        when(stateService.start(OWNER_ID))
                .thenReturn(new AppSumoLinkStart(
                        "a-ticket",
                        java.time.LocalDateTime.now()
                ));

        AppSumoLinkStart start = service.startLink();

        assertEquals("a-ticket", start.ticket());

        verify(stateService).start(OWNER_ID);
    }

    @Test
    void aCallbackWithoutATicketIsRejectedWithoutCallingAppSumo() {

        BusinessException exception = assertThrows(
                BusinessException.class,
                () -> service.stageLicense("a-code", "  ")
        );

        assertTrue(
                exception.getMessage().contains("identified"),
                "The failure must say the request could not be "
                        + "identified."
        );

        verify(apiClient, never()).exchangeAuthorizationCode(anyString());
    }

    @Test
    void aCallbackWithoutACodeIsRejectedWithoutCallingAppSumo() {

        assertThrows(
                BusinessException.class,
                () -> service.stageLicense(null, "a-ticket")
        );

        verify(apiClient, never()).exchangeAuthorizationCode(anyString());
    }

    @Test
    void aFailedExchangeLeavesTheFlowUnchanged() {

        when(apiClient.exchangeAuthorizationCode("a-code"))
                .thenThrow(new AppSumoApiException(
                        "The AppSumo authorization could not be "
                                + "completed."
                ));

        assertThrows(
                AppSumoApiException.class,
                () -> service.stageLicense("a-code", "a-ticket")
        );

        verify(stateService, never()).stage(
                anyString(), anyString(), any(), any());
    }

    @Test
    void aCallbackStagesTheLicenceAndNeverLinksIt() {

        when(apiClient.exchangeAuthorizationCode("a-code"))
                .thenReturn(new AppSumoApiClient.AppSumoTokenResponse(
                        "an-access-token", 3600));

        when(apiClient.fetchLicense("an-access-token"))
                .thenReturn(new AppSumoApiClient.AppSumoLicenseResponse(
                        LICENSE_KEY, "active"));

        when(apiClient.fetchLicenseDetails(LICENSE_KEY))
                .thenReturn(new AppSumoApiClient.AppSumoLicenseDetails(
                        LICENSE_KEY, "active", 2));

        when(stateService.stage(
                eq("a-ticket"),
                eq(LICENSE_KEY),
                eq("active"),
                eq(2)))
                .thenReturn(new AppSumoStagedLicense(
                        STATE_ID,
                        "********",
                        "active",
                        2,
                        java.time.LocalDateTime.now(),
                        java.time.LocalDateTime.now()
                ));

        AppSumoStagedLicense staged =
                service.stageLicense("a-code", "a-ticket");

        assertEquals(STATE_ID, staged.stateId());

        assertFalse(
                staged.maskedKey().contains(LICENSE_KEY),
                "The complete license key must never reach the client."
        );

        verify(linkService, never()).link(
                anyString(), any(), any(), any());
    }

    @Test
    void aCallbackSurvivesTheLicensingApiBeingUnavailable() {

        when(apiClient.exchangeAuthorizationCode("a-code"))
                .thenReturn(new AppSumoApiClient.AppSumoTokenResponse(
                        "an-access-token", 3600));

        when(apiClient.fetchLicense("an-access-token"))
                .thenReturn(new AppSumoApiClient.AppSumoLicenseResponse(
                        LICENSE_KEY, "active"));

        when(apiClient.fetchLicenseDetails(LICENSE_KEY))
                .thenThrow(new AppSumoApiException(
                        "The AppSumo license details could not be "
                                + "retrieved."
                ));

        when(stateService.stage(
                eq("a-ticket"),
                eq(LICENSE_KEY),
                eq("active"),
                eq(null)))
                .thenReturn(new AppSumoStagedLicense(
                        STATE_ID,
                        "********",
                        "active",
                        null,
                        java.time.LocalDateTime.now(),
                        java.time.LocalDateTime.now()
                ));

        AppSumoStagedLicense staged =
                service.stageLicense("a-code", "a-ticket");

        assertEquals(STATE_ID, staged.stateId());
    }

    @Test
    void confirmingAStateOfAnotherOwnerIsRejected() {

        AppSumoOAuthState state =
                state(AppSumoOAuthFlowStatus.STAGED);

        when(customerSecurity.getCurrentUserId()).thenReturn(999L);

        /*
         * The confirmation locks the owner row of the request first,
         * before it looks at the flow. The lock belongs to the owner
         * that is asking, not to the owner of the flow.
         */
        when(messOwnerRepository.findByIdForUpdate(999L))
                .thenReturn(Optional.of(owner()));

        when(stateRepository.findByIdForUpdate(STATE_ID))
                .thenReturn(Optional.of(state));

        assertThrows(
                BusinessException.class,
                () -> service.confirmLink(STATE_ID)
        );

        verify(linkService, never()).link(
                anyString(), any(), any(), any());
    }

    @Test
    void confirmingAnExpiredStateIsRejectedAndNeverLinks() {

        AppSumoOAuthState state =
                state(AppSumoOAuthFlowStatus.STAGED);

        state.setExpiresAt(java.time.LocalDateTime.now(
                Clock.fixed(NOW, ZoneId.of("Asia/Kolkata"))
        ).minusMinutes(1));

        when(customerSecurity.getCurrentUserId()).thenReturn(OWNER_ID);
        when(customerSecurity.getCurrentMessId()).thenReturn(MESS_ID);

        when(messOwnerRepository.findByIdForUpdate(OWNER_ID))
                .thenReturn(Optional.of(owner()));

        when(stateRepository.findByIdForUpdate(STATE_ID))
                .thenReturn(Optional.of(state));

        assertThrows(
                BusinessException.class,
                () -> service.confirmLink(STATE_ID)
        );

        verify(linkService, never()).link(
                anyString(), any(), any(), any());
    }

    @Test
    void confirmingASupersededStateIsRejectedAndNeverLinks() {

        AppSumoOAuthState state =
                state(AppSumoOAuthFlowStatus.SUPERSEDED);

        when(customerSecurity.getCurrentUserId()).thenReturn(OWNER_ID);
        when(customerSecurity.getCurrentMessId()).thenReturn(MESS_ID);

        when(messOwnerRepository.findByIdForUpdate(OWNER_ID))
                .thenReturn(Optional.of(owner()));

        when(stateRepository.findByIdForUpdate(STATE_ID))
                .thenReturn(Optional.of(state));

        assertThrows(
                BusinessException.class,
                () -> service.confirmLink(STATE_ID)
        );

        verify(linkService, never()).link(
                anyString(), any(), any(), any());
    }

    @Test
    void confirmingAStateWithoutStagedMaterialIsRejected() {

        AppSumoOAuthState state =
                state(AppSumoOAuthFlowStatus.STAGED);

        when(customerSecurity.getCurrentUserId()).thenReturn(OWNER_ID);
        when(customerSecurity.getCurrentMessId()).thenReturn(MESS_ID);

        when(messOwnerRepository.findByIdForUpdate(OWNER_ID))
                .thenReturn(Optional.of(owner()));

        when(stateRepository.findByIdForUpdate(STATE_ID))
                .thenReturn(Optional.of(state));

        assertThrows(
                BusinessException.class,
                () -> service.confirmLink(STATE_ID)
        );

        verify(linkService, never()).link(
                anyString(), any(), any(), any());
    }

    @Test
    void aRepeatedConfirmationOfAConfirmedFlowIsIdempotent() {

        AppSumoOAuthState state =
                state(AppSumoOAuthFlowStatus.CONFIRMED);

        when(customerSecurity.getCurrentUserId()).thenReturn(OWNER_ID);
        when(customerSecurity.getCurrentMessId()).thenReturn(MESS_ID);

        when(messOwnerRepository.findByIdForUpdate(OWNER_ID))
                .thenReturn(Optional.of(owner()));

        when(stateRepository.findByIdForUpdate(STATE_ID))
                .thenReturn(Optional.of(state));

        when(linkService.currentLicenseOfMess(MESS_ID))
                .thenReturn(new AppSumoLinkedLicense(
                        true, "ACTIVE", "TIER_2", false, "********"));

        AppSumoLinkedLicense result = service.confirmLink(STATE_ID);

        assertTrue(result.linked());

        verify(linkService, never()).link(
                anyString(), any(), any(), any());
    }

    @Test
    void confirmingAStagedStateLinksTheLicenceAndConfirmsTheFlow() {

        AppSumoOAuthState state =
                state(AppSumoOAuthFlowStatus.STAGED);

        state.setLicenseKeyCiphertext("ciphertext".getBytes());
        state.setStagedLicenseStatus("active");
        state.setStagedLicenseTier(2);

        when(customerSecurity.getCurrentUserId()).thenReturn(OWNER_ID);
        when(customerSecurity.getCurrentMessId()).thenReturn(MESS_ID);

        when(messOwnerRepository.findByIdForUpdate(OWNER_ID))
                .thenReturn(Optional.of(owner()));

        when(stateRepository.findByIdForUpdate(STATE_ID))
                .thenReturn(Optional.of(state));

        when(cipher.decrypt("ciphertext".getBytes()))
                .thenReturn(LICENSE_KEY);

        when(apiClient.fetchLicenseDetails(LICENSE_KEY))
                .thenReturn(new AppSumoApiClient.AppSumoLicenseDetails(
                        LICENSE_KEY, "active", 2));

        when(linkService.link(
                eq(LICENSE_KEY),
                eq(MESS_ID),
                eq("active"),
                eq("TIER_2")))
                .thenReturn(new AppSumoLinkedLicense(
                        true, "ACTIVE", "TIER_2", true, "********"));

        when(messOwnerRepository.findByIdForUpdate(OWNER_ID))
                .thenReturn(Optional.of(owner()));

        AppSumoLinkedLicense result = service.confirmLink(STATE_ID);

        assertTrue(result.linked());
        assertTrue(result.reconciled());

        verify(stateService).confirmInCurrentTransaction(STATE_ID);
    }

    @Test
    void confirmingAStagedStateSucceedsWhenTheLicensingApiIsUnavailable() {

        AppSumoOAuthState state =
                state(AppSumoOAuthFlowStatus.STAGED);

        state.setLicenseKeyCiphertext("ciphertext".getBytes());
        state.setStagedLicenseStatus("inactive");
        state.setStagedLicenseTier(3);

        when(customerSecurity.getCurrentUserId()).thenReturn(OWNER_ID);
        when(customerSecurity.getCurrentMessId()).thenReturn(MESS_ID);

        when(messOwnerRepository.findByIdForUpdate(OWNER_ID))
                .thenReturn(Optional.of(owner()));

        when(stateRepository.findByIdForUpdate(STATE_ID))
                .thenReturn(Optional.of(state));

        when(cipher.decrypt("ciphertext".getBytes()))
                .thenReturn(LICENSE_KEY);

        when(apiClient.fetchLicenseDetails(LICENSE_KEY))
                .thenThrow(new AppSumoApiException(
                        "The AppSumo license details could not be "
                                + "retrieved."
                ));

        when(linkService.link(
                eq(LICENSE_KEY),
                eq(MESS_ID),
                eq("inactive"),
                eq("TIER_3")))
                .thenReturn(new AppSumoLinkedLicense(
                        true, "INACTIVE", "TIER_3", false, "********"));

        when(messOwnerRepository.findByIdForUpdate(OWNER_ID))
                .thenReturn(Optional.of(owner()));

        AppSumoLinkedLicense result = service.confirmLink(STATE_ID);

        assertTrue(result.linked());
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
        state.setExpiresAt(java.time.LocalDateTime.now(
                Clock.fixed(NOW, ZoneId.of("Asia/Kolkata"))
        ).plusMinutes(15));

        return state;
    }
}
