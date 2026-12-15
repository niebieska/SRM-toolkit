package pl.srm.registrationapi.registration.service.management;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;
import pl.srm.registrationapi.email.client.EmailServiceClient;
import pl.srm.registrationapi.registration.model.Registration;
import pl.srm.registrationapi.registration.repository.RegistrationRepository;

import java.math.BigDecimal;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

@Service
public class DepositNotificationService {
    private static final Logger LOGGER = LoggerFactory.getLogger(DepositNotificationService.class);
    private static final String TEMPLATE = "deposit-received";
    private static final DateTimeFormatter DATE_FORMAT = DateTimeFormatter.ofPattern("dd.MM.yyyy");

    private final RegistrationRepository registrations;
    private final EmailServiceClient emailServiceClient;
    private final ObjectMapper objectMapper;

    public DepositNotificationService(RegistrationRepository registrations,
                                     EmailServiceClient emailServiceClient,
                                     ObjectMapper objectMapper) {
        this.registrations = registrations;
        this.emailServiceClient = emailServiceClient;
        this.objectMapper = objectMapper;
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void sendDepositRecorded(DepositRecordedEvent event) {
        try {
            Registration registration = registrations.findByRegistrationCode(event.registrationCode()).orElse(null);
            if (registration == null) {
                LOGGER.warn("Deposit notification not prepared code={} reason=REGISTRATION_NOT_FOUND", event.registrationCode());
                return;
            }

            JsonNode root = objectMapper.readTree(registration.getPayload());
            JsonNode person = root.path("person");
            String registeredName = fullName(person, "Uczestnik");
            Map<String, String> variables = Map.of(
                    "registrationCode", registration.getRegistrationCode(),
                    "registeredName", registeredName,
                    "depositDate", DATE_FORMAT.format(event.paymentDate()),
                    "depositAmount", formatAmount(event.amount()));

            for (String recipient : recipients(registration, root)) {
                emailServiceClient.sendEmail(recipient, TEMPLATE, variables);
            }
        } catch (Exception exception) {
            LOGGER.error("Deposit notification preparation failed code={} template={} error={}",
                    event.registrationCode(), TEMPLATE, exception.getClass().getSimpleName());
        }
    }

    private List<String> recipients(Registration registration, JsonNode root) {
        JsonNode person = root.path("person");
        JsonNode guardian = root.path("guardian");
        if ("STAFF".equals(registration.getRegistrationType()) && registration.isMinor()) {
            LinkedHashMap<String, String> distinct = new LinkedHashMap<>();
            addRecipient(distinct, email(person));
            addRecipient(distinct, email(guardian));
            return List.copyOf(distinct.values());
        }
        return List.of(registration.isMinor() ? email(guardian) : email(person));
    }

    private void addRecipient(Map<String, String> recipients, String email) {
        if (email != null && !email.isBlank()) recipients.putIfAbsent(email.toLowerCase(Locale.ROOT), email);
    }

    private String email(JsonNode recipient) {
        return recipient.path("contact").path("email").asText("").trim();
    }

    private String fullName(JsonNode person, String fallback) {
        String name = (person.path("firstName").asText("").trim() + " "
                + person.path("lastName").asText("").trim()).trim();
        return name.isBlank() ? fallback : name;
    }

    private String formatAmount(BigDecimal amount) {
        DecimalFormat format = new DecimalFormat("#,##0.##", DecimalFormatSymbols.getInstance(Locale.forLanguageTag("pl-PL")));
        return format.format(amount) + " zł";
    }
}
