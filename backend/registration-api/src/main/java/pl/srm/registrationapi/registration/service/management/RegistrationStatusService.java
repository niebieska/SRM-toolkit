package pl.srm.registrationapi.registration.service.management;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pl.srm.registrationapi.registration.dto.request.StatusUpdateRequest;
import pl.srm.registrationapi.registration.exception.RegistrationException;
import pl.srm.registrationapi.registration.model.Registration;
import pl.srm.registrationapi.registration.model.RegistrationStatus;
import pl.srm.registrationapi.registration.repository.RegistrationRepository;
import pl.srm.registrationapi.registration.model.RegistrationStatusHistory;
import pl.srm.registrationapi.registration.repository.RegistrationStatusHistoryRepository;

import java.time.LocalDateTime;
import java.util.Objects;
import java.util.Set;

@Service
public class RegistrationStatusService {
    private static final String CANDIDATE_ANIMATOR = "kandydat_na_animatora";

    private static final Set<String> ALLOWED_STATUSES =
            Set.of(
                    RegistrationStatus.ACCEPTED.name(),
                    RegistrationStatus.WAITLIST.name(),
                    RegistrationStatus.REJECTED.name()
            );

    private final RegistrationRepository repository;
    private final RegistrationStatusHistoryRepository historyRepository;
    private final ObjectMapper objectMapper;

    public RegistrationStatusService(RegistrationRepository repository,
                                     RegistrationStatusHistoryRepository historyRepository,
                                     ObjectMapper objectMapper) {
        this.repository = repository;
        this.historyRepository = historyRepository;
        this.objectMapper = objectMapper;
    }

    @Transactional
    public Registration updateStatus(String code, StatusUpdateRequest request) {
        Registration registration = repository.findByRegistrationCodeForUpdate(code)
                .orElseThrow(() -> new RegistrationException(
                        "REGISTRATION_NOT_FOUND",
                        "Nie znaleziono zgłoszenia o podanym kodzie."
                ));

        String status = request.status() == null ? "" : request.status().trim().toUpperCase();

        if (!ALLOWED_STATUSES.contains(status)) {
            throw new RegistrationException("INVALID_STATUS", "Nieprawidłowy status zgłoszenia.");
        }

        String previousStatus = registration.getStatus();
        String variant = request.notificationVariant();
        boolean paidRegistration = requiresDeposit(registration);
        if ("WAITLIST_NO_DEPOSIT".equals(variant)
                && !("WAITLIST".equals(status) && "ACCEPTED".equals(previousStatus) && paidRegistration)) {
            throw new RegistrationException("INVALID_NOTIFICATION_VARIANT",
                    "Wiadomość o braku wpłaty jest dostępna tylko przy przenoszeniu zaakceptowanego zgłoszenia wymagającego zaliczki na listę rezerwową.");
        }
        if ("ACCEPTED_AFTER_DEPOSIT".equals(variant)
                && !("WAITLIST".equals(previousStatus) && "ACCEPTED".equals(status) && paidRegistration)) {
            throw new RegistrationException("INVALID_NOTIFICATION_VARIANT",
                    "Wiadomość po wpłacie zaliczki jest dostępna przy akceptacji z listy rezerwowej zgłoszenia wymagającego zaliczki.");
        }
        registration.setStatus(status);
        registration.setRejectionReason(
                "REJECTED".equals(status) ? trimToNull(request.rejectionReason()) : null
        );
        registration.setUpdatedAt(LocalDateTime.now());

        Registration saved = repository.save(registration);

        if (!Objects.equals(previousStatus, status)) {
            historyRepository.save(new RegistrationStatusHistory(
                    saved.getId(), previousStatus, status, saved.getUpdatedAt(),
                    request.actorAccountId(), request.actorUsername(), saved.getRejectionReason()
            ));
        }

        return saved;
    }

    private String trimToNull(String value) {
        if (value == null) return null;
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    private boolean requiresDeposit(Registration registration) {
        if ("PARTICIPANT".equals(registration.getRegistrationType())) return true;
        if (!"STAFF".equals(registration.getRegistrationType())) return false;
        try {
            JsonNode root = objectMapper.readTree(registration.getPayload());
            String role = root.path("role").asText("").trim();
            String subrole = root.path("subrole").asText("").trim();
            if (role.isBlank()) role = root.path("staff").path("role").asText("").trim();
            if (subrole.isBlank()) subrole = root.path("staff").path("subrole").asText("").trim();
            return CANDIDATE_ANIMATOR.equals(role) || CANDIDATE_ANIMATOR.equals(subrole);
        } catch (JsonProcessingException | IllegalArgumentException ignored) {
            return false;
        }
    }
}
