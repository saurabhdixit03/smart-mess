package com.smartmess.backend.service.impl;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import com.smartmess.backend.dto.request.UpdateAnalysisPeriodRequest;
import com.smartmess.backend.dto.response.MessSettingsResponse;
import com.smartmess.backend.entity.Mess;
import com.smartmess.backend.entity.MessSettings;
import com.smartmess.backend.exception.BusinessException;
import com.smartmess.backend.mapper.MessSettingsMapper;
import com.smartmess.backend.repository.MessRepository;
import com.smartmess.backend.repository.MessSettingsRepository;
import com.smartmess.backend.security.CustomerSecurity;
import com.smartmess.backend.service.NotificationService;

@ExtendWith(MockitoExtension.class)
class MessSettingsServiceImplTest {

    private static final Long MESS_ID = 1L;

    @Mock
    private MessSettingsRepository messSettingsRepository;

    @Mock
    private MessSettingsMapper messSettingsMapper;

    @Mock
    private NotificationService notificationService;

    @Mock
    private MessRepository messRepository;

    @Mock
    private CustomerSecurity customerSecurity;

    private MessSettingsServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new MessSettingsServiceImpl(
                messSettingsRepository,
                messSettingsMapper,
                notificationService,
                messRepository,
                customerSecurity
        );
    }

    @Test
    void shouldDefaultToSevenDaysWhenStoredValueIsNull() {

        MessSettings settings = new MessSettings();
        settings.setAnalysisPeriodDays(null);

        when(customerSecurity.getCurrentMessId())
                .thenReturn(MESS_ID);

        when(messSettingsRepository.findByMess_MessId(MESS_ID))
                .thenReturn(Optional.of(settings));

        when(messSettingsMapper.toResponse(settings))
                .thenReturn(response(null));

        MessSettingsResponse result = service.getSettings();

        assertEquals(
                7,
                result.analysisPeriodDays(),
                "A null stored analysis period must be returned as the "
                        + "default period."
        );
    }

    @Test
    void shouldReturnSavedAnalysisPeriod() {

        MessSettings settings = new MessSettings();
        settings.setAnalysisPeriodDays(15);

        when(customerSecurity.getCurrentMessId())
                .thenReturn(MESS_ID);

        when(messSettingsRepository.findByMess_MessId(MESS_ID))
                .thenReturn(Optional.of(settings));

        when(messSettingsMapper.toResponse(settings))
                .thenReturn(response(15));

        MessSettingsResponse result = service.getSettings();

        assertEquals(15, result.analysisPeriodDays());
    }

    @Test
    void shouldPersistSelectedAnalysisPeriod() {

        MessSettings settings = new MessSettings();
        settings.setAnalysisPeriodDays(7);

        when(customerSecurity.getCurrentMessId())
                .thenReturn(MESS_ID);

        when(messSettingsRepository.findByMess_MessId(MESS_ID))
                .thenReturn(Optional.of(settings));

        when(messSettingsRepository.save(settings))
                .thenReturn(settings);

        when(messSettingsMapper.toResponse(settings))
                .thenReturn(response(30));

        MessSettingsResponse result =
                service.updateAnalysisPeriod(
                        new UpdateAnalysisPeriodRequest(30)
                );

        assertEquals(30, result.analysisPeriodDays());
        assertEquals(30, settings.getAnalysisPeriodDays());
    }

    @Test
    void shouldRejectUnsupportedAnalysisPeriod() {

        assertThrows(
                BusinessException.class,
                () -> service.updateAnalysisPeriod(
                        new UpdateAnalysisPeriodRequest(10))
        );

        assertThrows(
                BusinessException.class,
                () -> service.updateAnalysisPeriod(
                        new UpdateAnalysisPeriodRequest(14))
        );

        assertThrows(
                BusinessException.class,
                () -> service.updateAnalysisPeriod(
                        new UpdateAnalysisPeriodRequest(31))
        );

        assertThrows(
                BusinessException.class,
                () -> service.updateAnalysisPeriod(
                        new UpdateAnalysisPeriodRequest(0))
        );
    }

    @Test
    void shouldNotNotifyCustomersWhenAnalysisPeriodChanges() {

        MessSettings settings = new MessSettings();
        settings.setAnalysisPeriodDays(7);

        when(customerSecurity.getCurrentMessId())
                .thenReturn(MESS_ID);

        when(messSettingsRepository.findByMess_MessId(MESS_ID))
                .thenReturn(Optional.of(settings));

        when(messSettingsRepository.save(settings))
                .thenReturn(settings);

        when(messSettingsMapper.toResponse(settings))
                .thenReturn(response(30));

        service.updateAnalysisPeriod(
                new UpdateAnalysisPeriodRequest(30)
        );

        verifyNoInteractions(notificationService);
    }

    @Test
    void shouldCreateSettingsWhenAbsent() {

        Mess mess = new Mess();
        mess.setMessId(MESS_ID);

        when(customerSecurity.getCurrentMessId())
                .thenReturn(MESS_ID);

        when(messSettingsRepository.findByMess_MessId(MESS_ID))
                .thenReturn(Optional.empty());

        when(messRepository.findById(MESS_ID))
                .thenReturn(Optional.of(mess));

        when(messSettingsRepository.save(
                org.mockito.ArgumentMatchers.any(MessSettings.class)))
                .thenAnswer(invocation ->
                        invocation.getArgument(0));

        when(messSettingsMapper.toResponse(
                org.mockito.ArgumentMatchers.any(MessSettings.class)))
                .thenAnswer(invocation -> {
                    MessSettings saved = invocation.getArgument(0);
                    return response(saved.getAnalysisPeriodDays());
                });

        MessSettingsResponse result =
                service.updateAnalysisPeriod(
                        new UpdateAnalysisPeriodRequest(15)
                );

        assertEquals(15, result.analysisPeriodDays());
    }

    private MessSettingsResponse response(Integer analysisPeriodDays) {

        return new MessSettingsResponse(
                1L,
                null,
                null,
                null,
                false,
                false,
                analysisPeriodDays,
                null,
                null
        );
    }
}
