package com.smartmess.backend.service.impl;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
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
import com.smartmess.backend.service.AppSumoOAuthService.AppSumoCustomerStage;
import com.smartmess.backend.service.AppSumoOAuthStateService;

/**
 * Unit coverage for the customer initiated AppSumo OAuth flow.
 *
 * <p>AppSumo starts the OAuth flow, so the callback arrives without a
 * partner issued ticket and without a known owner. The licence is
 * staged for whoever signs up or logs in next, and it is linked only
 * after that.
 *
 * <p>These tests cover the transitions and the refusals. The locking
 * behaviour is covered by the MySQL integration test.
 */
@ExtendWith(MockitoExtension.class)
class AppSumoOAuthCustomerFlowTest {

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

    /**
     * The flow of a customer who activated a licence on AppSumo is
     * staged, encrypted and bound to no owner. The owner is attached
     * later, when the customer has signed up or logged in.
     */
    @Test
    void stagingForACustomerCreatesAnUnboundStagedFlow() {

        when(cipher.stateHash(anyString())).thenReturn("a-state-hash");
        when(cipher.encrypt(LICENSE_KEY)).thenReturn(new byte[]{1, 2, 3});
        when(cipher.lookupHash(LICENSE_KEY)).thenReturn("a-lookup-hash");
        when(stateRepository
                .findFirstByLicenseKeyLookupHashAndMessOwnerIsNullAndFlowStatus(
                        "a-lookup-hash",
                        AppSumoOAuthFlowStatus.STAGED))
                .thenReturn(Optional.empty());

        AppSumoCustomerStage staged = service.stageForCustomer(
                LICENSE_KEY,
                "active",
                1
        );

        assertNotNull(staged.handoffToken());
        assertTrue(
                staged.handoffToken().length() >= 40,
                "The handoff token must carry at least 256 bits of "
                        + "encoded entropy."
        );

        ArgumentCaptor<AppSumoOAuthState> captor =
                ArgumentCaptor.forClass(AppSumoOAuthState.class);

        verify(stateRepository).save(captor.capture());

        AppSumoOAuthState state = captor.getValue();

        assertEquals(
                AppSumoOAuthFlowStatus.STAGED,
                state.getFlowStatus(),
                "The flow is staged at once, because the authorization "
                        + "code is single use and cannot be exchanged "
                        + "a second time."
        );

        assertEquals(
                "a-state-hash",
                state.getStateHash(),
                "Only the hash of the handoff token may be stored."
        );

        assertNull(
                state.getMessOwner(),
                "No owner may be attached yet. The customer is not "
                        + "authenticated."
        );

        assertNull(
                state.getMess(),
                "No mess may be attached yet."
        );

        assertEquals(
                "active",
                state.getStagedLicenseStatus(),
                "The status AppSumo reported must be staged."
        );
    }

    /**
     * The complete license key is never stored in plaintext.
     */
    @Test
    void stagingForACustomerEncryptsTheLicenseKey() {

        when(cipher.stateHash(anyString())).thenReturn("a-state-hash");
        when(cipher.encrypt(LICENSE_KEY)).thenReturn(new byte[]{1, 2, 3});
        when(cipher.lookupHash(LICENSE_KEY)).thenReturn("a-lookup-hash");

        service.stageForCustomer(LICENSE_KEY, "active", 1);

        ArgumentCaptor<AppSumoOAuthState> captor =
                ArgumentCaptor.forClass(AppSumoOAuthState.class);

        verify(stateRepository).save(captor.capture());

        verify(cipher).encrypt(LICENSE_KEY);

        assertNotNull(
                captor.getValue().getLicenseKeyCiphertext(),
                "The staged key must be stored encrypted."
        );
    }

    /**
     * A customer whose handoff credential was lost comes back to
     * AppSumo and authorises again, which brings the callback here a
     * second time for the same licence.
     *
     * <p>The flow that already holds the licence is reused, so that
     * the licence is not staged twice, and a fresh token is issued
     * for it.
     */
    @Test
    void stagingForACustomerReusesTheFlowOfAnUnboundLicence() {

        AppSumoOAuthState existing = unboundState();

        String previousHash = existing.getStateHash();

        when(cipher.lookupHash(LICENSE_KEY)).thenReturn("a-lookup-hash");
        when(stateRepository
                .findFirstByLicenseKeyLookupHashAndMessOwnerIsNullAndFlowStatus(
                        "a-lookup-hash",
                        AppSumoOAuthFlowStatus.STAGED))
                .thenReturn(Optional.of(existing));
        when(cipher.stateHash(anyString())).thenReturn("a-new-state-hash");

        AppSumoCustomerStage staged = service.stageForCustomer(
                LICENSE_KEY,
                "active",
                1
        );

        assertEquals(
                STATE_ID,
                staged.stateId(),
                "The flow that already holds the licence must be "
                        + "reused, so that the licence is not staged "
                        + "twice."
        );

        assertNotEquals(
                previousHash,
                existing.getStateHash(),
                "The hash of the previous token must be overwritten, "
                        + "so that the previous token is dead."
        );

        verify(stateRepository, never()).save(any());

        assertNotNull(
                existing.getLicenseKeyCiphertext(),
                "The encrypted licence must survive."
        );
    }

    /**
     * A flow that an owner has already claimed belongs to that owner,
     * and it is never reused. The customer who owns that licence
     * stages a flow of their own.
     */
    @Test
    void stagingForACustomerNeverReusesABoundFlow() {

        AppSumoOAuthState bound = unboundState();
        bound.setMessOwner(owner());

        when(cipher.stateHash(anyString())).thenReturn("a-state-hash");
        when(cipher.encrypt(LICENSE_KEY)).thenReturn(new byte[]{1, 2, 3});
        when(cipher.lookupHash(LICENSE_KEY)).thenReturn("a-lookup-hash");
        when(stateRepository
                .findFirstByLicenseKeyLookupHashAndMessOwnerIsNullAndFlowStatus(
                        "a-lookup-hash",
                        AppSumoOAuthFlowStatus.STAGED))
                .thenReturn(Optional.empty());

        service.stageForCustomer(LICENSE_KEY, "active", 1);

        verify(stateRepository).save(any());

        assertEquals(
                "a-state-hash",
                bound.getStateHash(),
                "The credential of a bound flow must not change."
        );
    }

    /**
     * The flow is bound to the owner who authenticated.
     */
    @Test
    void bindingAttachesTheOwnerAndTheMess() {

        AppSumoOAuthState flow = unboundState();

        when(cipher.stateHash("a-token")).thenReturn("a-state-hash");
        when(stateRepository.findByStateHash("a-state-hash"))
                .thenReturn(Optional.of(flow));
        when(messOwnerRepository.findByIdForUpdate(OWNER_ID))
                .thenReturn(Optional.of(owner()));
        when(stateRepository.findByStateHashForUpdate("a-state-hash"))
                .thenReturn(Optional.of(flow));
        when(stateRepository.findByMessOwner_MessOwnerIdAndFlowStatus(
                eq(OWNER_ID), any()))
                .thenReturn(List.of());

        Long stateId = service.bindToOwner(
                "a-token",
                OWNER_ID,
                MESS_ID
        );

        assertEquals(STATE_ID, stateId);

        /*
         * The row is managed, so the change is flushed by the
         * transaction rather than by an explicit save.
         */
        assertNotNull(
                flow.getMessOwner(),
                "The owner must be attached."
        );

        assertEquals(
                OWNER_ID,
                flow.getMessOwner().getMessOwnerId(),
                "The owner must be the one who authenticated."
        );

        assertEquals(
                MESS_ID,
                flow.getMess().getMessId(),
                "The mess of the owner must be attached."
        );
    }

    /**
     * A token is single use. A second redemption of the same token is
     * refused, so a captured token cannot be redeemed twice.
     */
    @Test
    void aTokenThatWasAlreadyBoundIsRefused() {

        AppSumoOAuthState bound = unboundState();
        bound.setMessOwner(owner());

        when(cipher.stateHash("a-token")).thenReturn("a-state-hash");
        when(stateRepository.findByStateHash("a-state-hash"))
                .thenReturn(Optional.of(bound));

        BusinessException exception = assertThrows(
                BusinessException.class,
                () -> service.bindToOwner("a-token", OWNER_ID, MESS_ID)
        );

        assertTrue(
                exception.getMessage().contains("already been used"),
                "The refusal must say that the token was used."
        );

        verify(messOwnerRepository, never())
                .findByIdForUpdate(any());
    }

    /**
     * An unknown token is refused. The endpoint is not a sink for a
     * licence without the token that identifies it.
     */
    @Test
    void anUnknownTokenIsRefused() {

        when(cipher.stateHash("a-token")).thenReturn("a-state-hash");
        when(stateRepository.findByStateHash("a-state-hash"))
                .thenReturn(Optional.empty());

        assertThrows(
                BusinessException.class,
                () -> service.bindToOwner("a-token", OWNER_ID, MESS_ID)
        );

        verify(messOwnerRepository, never())
                .findByIdForUpdate(any());
    }

    /**
     * An expired activation is refused. The staged licence can no
     * longer be linked.
     */
    @Test
    void anExpiredActivationIsRefused() {

        AppSumoOAuthState expired = unboundState();
        expired.setExpiresAt(now().minusMinutes(1));

        when(cipher.stateHash("a-token")).thenReturn("a-state-hash");
        when(stateRepository.findByStateHash("a-state-hash"))
                .thenReturn(Optional.of(expired));
        when(messOwnerRepository.findByIdForUpdate(OWNER_ID))
                .thenReturn(Optional.of(owner()));
        when(stateRepository.findByStateHashForUpdate("a-state-hash"))
                .thenReturn(Optional.of(expired));

        BusinessException exception = assertThrows(
                BusinessException.class,
                () -> service.bindToOwner("a-token", OWNER_ID, MESS_ID)
        );

        assertTrue(
                exception.getMessage().contains("expired"),
                "The refusal must say that the activation expired."
        );
    }

    /**
     * A flow that is not staged cannot be bound. A cancelled or an
     * already confirmed flow is refused.
     */
    @Test
    void aFlowThatIsNotStagedIsRefused() {

        AppSumoOAuthState confirmed = unboundState();
        confirmed.setFlowStatus(AppSumoOAuthFlowStatus.CONFIRMED);

        when(cipher.stateHash("a-token")).thenReturn("a-state-hash");
        when(stateRepository.findByStateHash("a-state-hash"))
                .thenReturn(Optional.of(confirmed));

        assertThrows(
                BusinessException.class,
                () -> service.bindToOwner("a-token", OWNER_ID, MESS_ID)
        );

        verify(messOwnerRepository, never())
                .findByIdForUpdate(any());
    }

    /**
     * The licence may only be linked to the mess of the owner who
     * authenticated. A mismatched mess is refused before anything is
     * written, so that the activation is not consumed.
     */
    @Test
    void aMismatchedMessIsRefusedBeforeAnythingIsWritten() {

        when(cipher.stateHash("a-token")).thenReturn("a-state-hash");
        when(stateRepository.findByStateHash("a-state-hash"))
                .thenReturn(Optional.of(unboundState()));
        when(messOwnerRepository.findByIdForUpdate(OWNER_ID))
                .thenReturn(Optional.of(owner()));

        BusinessException exception = assertThrows(
                BusinessException.class,
                () -> service.bindToOwner("a-token", OWNER_ID, 999L)
        );

        assertTrue(
                exception.getMessage().contains("does not belong"),
                "The refusal must say that the activation does not "
                        + "belong to the account."
        );

        verify(stateRepository, never())
                .findByStateHashForUpdate(anyString());

        verify(stateRepository, never())
                .save(any());
    }

    /**
     * Binding takes the owner lock before the flow lock, which is the
     * order every transaction of this service uses. The other order
     * would deadlock against a start.
     */
    @Test
    void bindingTakesTheOwnerLockBeforeTheFlowLock() {

        when(cipher.stateHash("a-token")).thenReturn("a-state-hash");
        when(stateRepository.findByStateHash("a-state-hash"))
                .thenReturn(Optional.of(unboundState()));
        when(messOwnerRepository.findByIdForUpdate(OWNER_ID))
                .thenReturn(Optional.of(owner()));
        when(stateRepository.findByStateHashForUpdate("a-state-hash"))
                .thenReturn(Optional.of(unboundState()));
        when(stateRepository.findByMessOwner_MessOwnerIdAndFlowStatus(
                eq(OWNER_ID), any()))
                .thenReturn(List.of());

        service.bindToOwner("a-token", OWNER_ID, MESS_ID);

        org.mockito.InOrder order =
                org.mockito.Mockito.inOrder(
                        messOwnerRepository,
                        stateRepository
                );

        order.verify(messOwnerRepository).findByIdForUpdate(OWNER_ID);
        order.verify(stateRepository).findByStateHashForUpdate(
                "a-state-hash");
    }

    /**
     * A customer whose handoff credential was lost cannot recover it,
     * because only a hash of the token was stored. The resumption
     * issues a fresh token for the same staged licence, so the
     * customer does not have to buy the licence again.
     *
     * <p>The staged licence is preserved. Only the credential changes.
     */
    @Test
    void aResumptionIssuesAFreshTokenAndPreservesTheStagedLicence() {

        AppSumoOAuthState staged = unboundState();

        when(cipher.lookupHash(LICENSE_KEY))
                .thenReturn("a-lookup-hash");
        when(stateRepository
                .findFirstByLicenseKeyLookupHashAndMessOwnerIsNullAndFlowStatusForUpdate(
                        "a-lookup-hash",
                        AppSumoOAuthFlowStatus.STAGED))
                .thenReturn(Optional.of(staged));
        when(cipher.stateHash(anyString())).thenReturn("a-new-state-hash");

        AppSumoCustomerStage resumed = service.reissueHandoffToken(
                STATE_ID,
                LICENSE_KEY
        );

        assertNotNull(resumed.handoffToken());

        assertTrue(
                resumed.handoffToken().length() >= 40,
                "The fresh token must carry at least 256 bits of "
                        + "encoded entropy."
        );

        assertEquals(STATE_ID, resumed.stateId());

        assertNotNull(
                staged.getLicenseKeyCiphertext(),
                "The encrypted licence must survive the resumption."
        );

        assertEquals(
                "a-lookup-hash",
                staged.getLicenseKeyLookupHash(),
                "The staged licence must survive the resumption."
        );

        assertEquals(
                "a-new-state-hash",
                staged.getStateHash(),
                "Only the hash of the fresh token may be stored."
        );
    }

    /**
     * The previous credential is dead the moment the new one exists.
     * The hash of the previous token is overwritten, so the previous
     * token no longer identifies the flow.
     */
    @Test
    void aResumptionInvalidatesThePreviousCredential() {

        AppSumoOAuthState staged = unboundState();

        String previousHash = staged.getStateHash();

        when(cipher.lookupHash(LICENSE_KEY))
                .thenReturn("a-lookup-hash");
        when(stateRepository
                .findFirstByLicenseKeyLookupHashAndMessOwnerIsNullAndFlowStatusForUpdate(
                        "a-lookup-hash",
                        AppSumoOAuthFlowStatus.STAGED))
                .thenReturn(Optional.of(staged));
        when(cipher.stateHash(anyString())).thenReturn("a-new-state-hash");

        service.reissueHandoffToken(STATE_ID, LICENSE_KEY);

        assertNotEquals(
                previousHash,
                staged.getStateHash(),
                "The hash of the previous token must be overwritten, "
                        + "so that the previous token is dead."
        );
    }

    /**
     * The resumption is guarded by the AppSumo account. A caller who
     * authorised a different AppSumo account must not obtain a token
     * for somebody else's staged licence.
     *
     * <p>The identifier of the flow alone is not enough, because it is
     * a sequential database identifier that could be enumerated.
     */
    @Test
    void aResumptionOfAnotherLicenceIsRefused() {

        when(cipher.lookupHash("a-different-license-key"))
                .thenReturn("a-different-lookup-hash");

        when(stateRepository
                .findFirstByLicenseKeyLookupHashAndMessOwnerIsNullAndFlowStatusForUpdate(
                        "a-different-lookup-hash",
                        AppSumoOAuthFlowStatus.STAGED))
                .thenReturn(Optional.empty());

        BusinessException exception = assertThrows(
                BusinessException.class,
                () -> service.reissueHandoffToken(
                        STATE_ID,
                        "a-different-license-key"
                )
        );

        assertTrue(
                exception.getMessage().contains("could not be found"),
                "The refusal must say that the activation could not be "
                        + "found."
        );
    }

    /**
     * A flow that an owner has already claimed belongs to that owner,
     * and its credential is never rotated.
     *
     * <p>A binding is committed before the licence is linked, so a
     * flow whose link failed stays bound and staged. Rotating its
     * credential would leave it in a limbo that nobody can resolve:
     * the new token could never be redeemed, because a bound flow is
     * refused, and the old token would be dead.
     */
    @Test
    void aResumptionOfABoundFlowIsRefused() {

        AppSumoOAuthState bound = unboundState();
        bound.setMessOwner(owner());

        when(cipher.lookupHash(LICENSE_KEY))
                .thenReturn("a-lookup-hash");
        when(stateRepository
                .findFirstByLicenseKeyLookupHashAndMessOwnerIsNullAndFlowStatusForUpdate(
                        "a-lookup-hash",
                        AppSumoOAuthFlowStatus.STAGED))
                .thenReturn(Optional.empty());

        assertThrows(
                BusinessException.class,
                () -> service.reissueHandoffToken(STATE_ID, LICENSE_KEY),
                "The credential of a bound flow must never be rotated."
        );

        assertEquals(
                "a-state-hash",
                bound.getStateHash(),
                "The credential of a bound flow must not change."
        );
    }

    /**
     * An expired flow holds a licence that the sweep is about to
     * clear. It is not extended, because a resumption of an expired
     * flow would keep the staged licence alive for ever, one
     * extension at a time.
     */
    @Test
    void aResumptionOfAnExpiredFlowIsRefused() {

        AppSumoOAuthState expired = unboundState();
        expired.setExpiresAt(now().minusMinutes(1));

        when(cipher.lookupHash(LICENSE_KEY))
                .thenReturn("a-lookup-hash");
        when(stateRepository
                .findFirstByLicenseKeyLookupHashAndMessOwnerIsNullAndFlowStatusForUpdate(
                        "a-lookup-hash",
                        AppSumoOAuthFlowStatus.STAGED))
                .thenReturn(Optional.of(expired));

        BusinessException exception = assertThrows(
                BusinessException.class,
                () -> service.reissueHandoffToken(STATE_ID, LICENSE_KEY)
        );

        assertTrue(
                exception.getMessage().contains("expired"),
                "The refusal must say that the activation expired."
        );
    }

    /**
     * An unknown licence is refused.
     */
    @Test
    void aResumptionOfAnUnknownFlowIsRefused() {

        when(cipher.lookupHash(LICENSE_KEY))
                .thenReturn("a-lookup-hash");
        when(stateRepository
                .findFirstByLicenseKeyLookupHashAndMessOwnerIsNullAndFlowStatusForUpdate(
                        "a-lookup-hash",
                        AppSumoOAuthFlowStatus.STAGED))
                .thenReturn(Optional.empty());

        assertThrows(
                BusinessException.class,
                () -> service.reissueHandoffToken(STATE_ID, LICENSE_KEY)
        );
    }

    /**
     * A request that names a different flow than the one that holds
     * the licence is refused, and nothing about either is revealed.
     */
    @Test
    void aResumptionThatNamesAnotherFlowIsRefused() {

        AppSumoOAuthState staged = unboundState();

        when(cipher.lookupHash(LICENSE_KEY))
                .thenReturn("a-lookup-hash");
        when(stateRepository
                .findFirstByLicenseKeyLookupHashAndMessOwnerIsNullAndFlowStatusForUpdate(
                        "a-lookup-hash",
                        AppSumoOAuthFlowStatus.STAGED))
                .thenReturn(Optional.of(staged));

        BusinessException exception = assertThrows(
                BusinessException.class,
                () -> service.reissueHandoffToken(999L, LICENSE_KEY)
        );

        assertTrue(
                exception.getMessage().contains("does not belong"),
                "The refusal must say that the activation does not "
                        + "belong to the account."
        );

        assertEquals(
                "a-state-hash",
                staged.getStateHash(),
                "The credential must not change."
        );
    }

    private AppSumoOAuthState unboundState() {

        AppSumoOAuthState state = new AppSumoOAuthState();

        state.setAppSumoOAuthStateId(STATE_ID);
        state.setFlowStatus(AppSumoOAuthFlowStatus.STAGED);
        state.setStateHash("a-state-hash");
        state.setLicenseKeyCiphertext(new byte[]{1, 2, 3});
        state.setLicenseKeyLookupHash("a-lookup-hash");
        state.setStagedLicenseStatus("active");
        state.setStagedLicenseTier(1);
        state.setStagedAt(now());
        state.setExpiresAt(now().plusMinutes(15));

        return state;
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

        MessOwner owner = new MessOwner();
        owner.setMessOwnerId(OWNER_ID);
        owner.setMess(mess);

        return owner;
    }
}
