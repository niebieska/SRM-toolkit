package pl.srm.registrationapi.registration.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import pl.srm.registrationapi.registration.dto.request.StatusUpdateRequest;
import pl.srm.registrationapi.registration.exception.RegistrationException;
import pl.srm.registrationapi.registration.model.Registration;
import pl.srm.registrationapi.registration.model.RegistrationStatusHistory;
import pl.srm.registrationapi.registration.repository.RegistrationRepository;
import pl.srm.registrationapi.registration.repository.RegistrationStatusHistoryRepository;
import pl.srm.registrationapi.registration.service.management.RegistrationStatusService;

import java.time.LocalDateTime;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class RegistrationStatusServiceTest {

    private final RegistrationRepository repository = mock(RegistrationRepository.class);
    private final RegistrationStatusHistoryRepository historyRepository = mock(RegistrationStatusHistoryRepository.class);
    private final RegistrationStatusService service = new RegistrationStatusService(repository, historyRepository, new ObjectMapper());

    @Test
    void acceptsWaitlistStatusAndClearsRejectionReason() {
        Registration registration = registration("REJECTED", "Brak miejsc");
        when(repository.findByRegistrationCodeForUpdate("REG-P-ZAGLE26T1-1")).thenReturn(Optional.of(registration));
        when(repository.save(registration)).thenReturn(registration);

        Registration saved = service.updateStatus(
                "REG-P-ZAGLE26T1-1",
                request("WAITLIST", "ignorowane")
        );

        assertEquals("WAITLIST", saved.getStatus());
        assertNull(saved.getRejectionReason());
        assertNotNull(saved.getUpdatedAt());
        verify(repository).save(registration);
        var history = org.mockito.ArgumentCaptor.forClass(RegistrationStatusHistory.class);
        verify(historyRepository).save(history.capture());
        assertEquals("REJECTED", history.getValue().getPreviousStatus());
        assertEquals("WAITLIST", history.getValue().getNewStatus());
        assertEquals("operator-123", history.getValue().getActorAccountId());
        assertEquals("operator", history.getValue().getActorUsername());
    }

    @Test
    void keepsTrimmedRejectionReasonForRejectedStatus() {
        Registration registration = registration("NEW", null);
        when(repository.findByRegistrationCodeForUpdate("REG-P-ZAGLE26T1-1")).thenReturn(Optional.of(registration));
        when(repository.save(registration)).thenReturn(registration);

        Registration saved = service.updateStatus(
                "REG-P-ZAGLE26T1-1",
                request("REJECTED", "  Brak wymaganych dokumentow  ")
        );

        assertEquals("REJECTED", saved.getStatus());
        assertEquals("Brak wymaganych dokumentow", saved.getRejectionReason());
        var history = org.mockito.ArgumentCaptor.forClass(RegistrationStatusHistory.class);
        verify(historyRepository).save(history.capture());
        assertEquals("NEW", history.getValue().getPreviousStatus());
        assertEquals("Brak wymaganych dokumentow", history.getValue().getRejectionReason());
    }

    @Test
    void doesNotAddHistoryWhenTheStatusIsUnchanged() {
        Registration registration = registration("ACCEPTED", null);
        when(repository.findByRegistrationCodeForUpdate("REG-P-ZAGLE26T1-1")).thenReturn(Optional.of(registration));
        when(repository.save(registration)).thenReturn(registration);

        service.updateStatus("REG-P-ZAGLE26T1-1", request("ACCEPTED", null));

        verifyNoInteractions(historyRepository);
    }

    @Test
    void rejectsUnsupportedStatusWithoutSavingOrNotifying() {
        Registration registration = registration("NEW", null);
        when(repository.findByRegistrationCodeForUpdate("REG-P-ZAGLE26T1-1")).thenReturn(Optional.of(registration));

        RegistrationException exception = assertThrows(
                RegistrationException.class,
                () -> service.updateStatus("REG-P-ZAGLE26T1-1", request("NEW", null))
        );

        assertEquals("INVALID_STATUS", exception.getCode());
        verify(repository).findByRegistrationCodeForUpdate("REG-P-ZAGLE26T1-1");
        verify(repository, never()).save(any());
        verifyNoInteractions(historyRepository);
    }

    @Test
    void rejectsNoDepositVariantForNonPayingStaff() {
        Registration registration = registration("NEW", null);
        registration.setRegistrationType("STAFF");
        when(repository.findByRegistrationCodeForUpdate("REG-P-ZAGLE26T1-1")).thenReturn(Optional.of(registration));

        RegistrationException exception = assertThrows(RegistrationException.class,
                () -> service.updateStatus("REG-P-ZAGLE26T1-1", request("WAITLIST", null, "WAITLIST_NO_DEPOSIT")));

        assertEquals("INVALID_NOTIFICATION_VARIANT", exception.getCode());
        verify(repository, never()).save(any());
        verifyNoInteractions(historyRepository);
    }

    @Test
    void allowsNoDepositVariantForCandidateAnimator() {
        Registration registration = registration("ACCEPTED", null);
        registration.setRegistrationType("STAFF");
        registration.setPayload("{\"person\":{},\"role\":\"animator\",\"subrole\":\"kandydat_na_animatora\"}");
        when(repository.findByRegistrationCodeForUpdate("REG-P-ZAGLE26T1-1")).thenReturn(Optional.of(registration));
        when(repository.save(registration)).thenReturn(registration);

        Registration saved = service.updateStatus("REG-P-ZAGLE26T1-1",
                request("WAITLIST", null, "WAITLIST_NO_DEPOSIT"));

        assertEquals("WAITLIST", saved.getStatus());
        verify(repository).save(registration);
        verify(historyRepository).save(any(RegistrationStatusHistory.class));
    }

    @Test
    void rejectsNoDepositVariantForNewPaidRegistration() {
        Registration registration = registration("NEW", null);
        when(repository.findByRegistrationCodeForUpdate("REG-P-ZAGLE26T1-1")).thenReturn(Optional.of(registration));

        RegistrationException exception = assertThrows(RegistrationException.class,
                () -> service.updateStatus("REG-P-ZAGLE26T1-1",
                        request("WAITLIST", null, "WAITLIST_NO_DEPOSIT")));

        assertEquals("INVALID_NOTIFICATION_VARIANT", exception.getCode());
        verify(repository, never()).save(any());
        verifyNoInteractions(historyRepository);
    }

    @Test
    void rejectsAfterDepositVariantForNonPayingStaff() {
        Registration registration = registration("WAITLIST", null);
        registration.setRegistrationType("STAFF");
        when(repository.findByRegistrationCodeForUpdate("REG-P-ZAGLE26T1-1")).thenReturn(Optional.of(registration));

        RegistrationException exception = assertThrows(RegistrationException.class,
                () -> service.updateStatus("REG-P-ZAGLE26T1-1", request("ACCEPTED", null, "ACCEPTED_AFTER_DEPOSIT")));

        assertEquals("INVALID_NOTIFICATION_VARIANT", exception.getCode());
        verify(repository, never()).save(any());
        verifyNoInteractions(historyRepository);
    }

    @Test
    void allowsAfterDepositVariantWhenAcceptingPayingCandidateFromWaitlist() {
        Registration registration = registration("WAITLIST", null);
        registration.setRegistrationType("STAFF");
        registration.setPayload("{\"person\":{},\"role\":\"animator\",\"subrole\":\"kandydat_na_animatora\"}");
        when(repository.findByRegistrationCodeForUpdate("REG-P-ZAGLE26T1-1")).thenReturn(Optional.of(registration));
        when(repository.save(registration)).thenReturn(registration);

        Registration saved = service.updateStatus("REG-P-ZAGLE26T1-1",
                request("ACCEPTED", null, "ACCEPTED_AFTER_DEPOSIT"));

        assertEquals("ACCEPTED", saved.getStatus());
        verify(repository).save(registration);
        verify(historyRepository).save(any(RegistrationStatusHistory.class));
    }

    private StatusUpdateRequest request(String status, String rejectionReason) {
        return new StatusUpdateRequest(status, rejectionReason, "operator-123", "operator");
    }

    private StatusUpdateRequest request(String status, String rejectionReason, String notificationVariant) {
        return new StatusUpdateRequest(status, rejectionReason, "operator-123", "operator", notificationVariant);
    }

    private Registration registration(String status, String rejectionReason) {
        Registration registration = new Registration(
                "REG-P-ZAGLE26T1-1",
                "PARTICIPANT",
                "ZAGLE26T1",
                "hash",
                false,
                status,
                rejectionReason,
                "{\"person\":{\"firstName\":\"Jan\",\"lastName\":\"Kowalski\",\"contact\":{\"email\":\"jan@example.com\"}}}",
                LocalDateTime.of(2026, 5, 1, 10, 0),
                null
        );
        registration.setId(42L);
        return registration;
    }
}
