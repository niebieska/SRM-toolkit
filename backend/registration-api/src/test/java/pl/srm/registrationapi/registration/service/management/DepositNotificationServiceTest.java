package pl.srm.registrationapi.registration.service.management;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import pl.srm.registrationapi.email.client.EmailServiceClient;
import pl.srm.registrationapi.registration.model.Registration;
import pl.srm.registrationapi.registration.repository.RegistrationRepository;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class DepositNotificationServiceTest {
    private static final String CODE = "REG-P-T1-1";

    @Mock RegistrationRepository registrations;
    @Mock EmailServiceClient emailServiceClient;

    private DepositNotificationService service;

    @BeforeEach
    void setUp() {
        service = new DepositNotificationService(registrations, emailServiceClient, new ObjectMapper());
    }

    @Test
    void adultParticipantGetsConfirmationWithFormattedPaymentDetails() {
        registration("PARTICIPANT", false, """
                {"person":{"firstName":"Anna","lastName":"Testowa","contact":{"email":"anna@example.test"}}}
                """);

        service.sendDepositRecorded(event());

        ArgumentCaptor<Map<String, String>> variables = ArgumentCaptor.forClass(Map.class);
        verify(emailServiceClient).sendEmail(eq("anna@example.test"), eq("deposit-received"), variables.capture());
        assertEquals(CODE, variables.getValue().get("registrationCode"));
        assertEquals("Anna Testowa", variables.getValue().get("registeredName"));
        assertEquals("01.12.2026", variables.getValue().get("depositDate"));
        assertEquals("500 zł", variables.getValue().get("depositAmount"));
    }

    @Test
    void minorParticipantNotificationGoesToGuardian() {
        registration("PARTICIPANT", true, """
                {"person":{"firstName":"Anna","lastName":"Testowa","contact":{"email":"anna@example.test"}},
                 "guardian":{"contact":{"email":"guardian@example.test"}}}
                """);

        service.sendDepositRecorded(event());

        verify(emailServiceClient).sendEmail(eq("guardian@example.test"), eq("deposit-received"), org.mockito.ArgumentMatchers.anyMap());
        verify(emailServiceClient, never()).sendEmail(eq("anna@example.test"), eq("deposit-received"), org.mockito.ArgumentMatchers.anyMap());
    }

    @Test
    void minorStaffNotificationGoesToStaffAndGuardianWithoutDuplicateAddresses() {
        registration("STAFF", true, """
                {"person":{"firstName":"Anna","lastName":"Testowa","contact":{"email":"anna@example.test"}},
                 "guardian":{"contact":{"email":"ANNA@example.test"}}}
                """);

        service.sendDepositRecorded(event());

        verify(emailServiceClient, org.mockito.Mockito.times(1)).sendEmail(
                eq("anna@example.test"), eq("deposit-received"), org.mockito.ArgumentMatchers.anyMap());
    }

    @Test
    void minorStaffNotificationGoesToBothStaffAndGuardianWhenAddressesDiffer() {
        registration("STAFF", true, """
                {"person":{"firstName":"Anna","lastName":"Testowa","contact":{"email":"anna@example.test"}},
                 "guardian":{"contact":{"email":"guardian@example.test"}}}
                """);

        service.sendDepositRecorded(event());

        verify(emailServiceClient).sendEmail(eq("anna@example.test"), eq("deposit-received"),
                org.mockito.ArgumentMatchers.anyMap());
        verify(emailServiceClient).sendEmail(eq("guardian@example.test"), eq("deposit-received"),
                org.mockito.ArgumentMatchers.anyMap());
    }

    @Test
    void invalidRegistrationPayloadDoesNotAttemptEmail() {
        registration("PARTICIPANT", false, "not-json");

        service.sendDepositRecorded(event());

        verify(emailServiceClient, never()).sendEmail(org.mockito.ArgumentMatchers.anyString(),
                org.mockito.ArgumentMatchers.anyString(), org.mockito.ArgumentMatchers.anyMap());
    }

    private void registration(String type, boolean minor, String payload) {
        Registration registration = new Registration(CODE, type, "T1", "hash", minor,
                "ACCEPTED", null, payload, LocalDateTime.now(), null);
        when(registrations.findByRegistrationCode(CODE)).thenReturn(Optional.of(registration));
    }

    private DepositRecordedEvent event() {
        return new DepositRecordedEvent(CODE, LocalDate.of(2026, 12, 1), new BigDecimal("500.00"));
    }
}
