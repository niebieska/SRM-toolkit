package pl.srm.registrationapi.registration.service.management;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import pl.srm.registrationapi.registration.dto.response.RegistrationDetailResponse;
import pl.srm.registrationapi.registration.dto.response.RegistrationStatusHistoryEntryResponse;
import pl.srm.registrationapi.registration.dto.response.RegistrationEditHistoryEntryResponse;
import pl.srm.registrationapi.registration.dto.response.RegistrationSummaryResponse;
import pl.srm.registrationapi.registration.dto.request.StatusUpdateRequest;
import pl.srm.registrationapi.registration.model.Registration;
import pl.srm.registrationapi.registration.exception.RegistrationException;
import pl.srm.registrationapi.registration.model.RegistrationType;
import pl.srm.registrationapi.registration.repository.RegistrationRepository;
import pl.srm.registrationapi.registration.repository.RegistrationStatusHistoryRepository;
import pl.srm.registrationapi.registration.repository.RegistrationEditHistoryRepository;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;
import org.springframework.data.domain.Sort;
import pl.srm.registrationapi.registration.service.submission.RegistrationService;
import pl.srm.registrationapi.registration.util.PeselHelper;

@Service
public class RegistrationManagementService {
    private static final Logger LOGGER = LoggerFactory.getLogger(RegistrationManagementService.class);

    private static final Set<String> ALLOWED_STATUSES = Set.of("ACCEPTED", "REJECTED");

    private final RegistrationRepository repository;
    private final RegistrationStatusHistoryRepository historyRepository;
    private final RegistrationEditHistoryRepository editHistoryRepository;
    private final ObjectMapper objectMapper;
    private final PeselHelper peselHelper;
    private final RegistrationStatusService  statusService;
    private final StatusNotificationService notificationService;

    public RegistrationManagementService(RegistrationRepository repository,
                                         RegistrationStatusHistoryRepository historyRepository,
                                         RegistrationEditHistoryRepository editHistoryRepository,
                                         ObjectMapper objectMapper,
                                         PeselHelper peselHelper, RegistrationStatusService statusService,
                                         StatusNotificationService notificationService) {
        this.repository = repository;
        this.historyRepository = historyRepository;
        this.editHistoryRepository = editHistoryRepository;
        this.objectMapper = objectMapper;
        this.peselHelper = peselHelper;
        this.statusService = statusService;
        this.notificationService = notificationService;
    }

    public RegistrationSummaryResponse getByCode(String code) {
        return toSummary(findByCode(code));
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public RegistrationDetailResponse getDetailByCode(String code) {
        Registration registration = findByCode(code);
        RegistrationSummaryResponse summary = toSummary(registration);
        return new RegistrationDetailResponse(
                summary.registrationCode(),
                summary.registrationType(),
                registration.getSource().name(),
                summary.turnusCode(),
                summary.minor(),
                summary.status(),
                summary.rejectionReason(),
                summary.createdAt(),
                summary.firstName(),
                summary.lastName(),
                summary.age(),
                registration.getPayload(),
                historyRepository.findByRegistrationIdOrderByChangedAtDescIdDesc(registration.getId()).stream()
                        .map(entry -> new RegistrationStatusHistoryEntryResponse(
                                entry.getId(), entry.getPreviousStatus(), entry.getNewStatus(),
                                entry.getChangedAt(), entry.getActorUsername(), entry.getRejectionReason()
                        ))
                        .toList(),
                registration.getVersion(),
                editHistoryRepository.findByRegistrationIdOrderByChangedAtDescIdDesc(registration.getId()).stream()
                        .map(entry -> {
                            try {
                                return new RegistrationEditHistoryEntryResponse(entry.getId(), entry.getChangedAt(),
                                        entry.getActorUsername(), objectMapper.readValue(entry.getChangedFields(),
                                        objectMapper.getTypeFactory().constructCollectionType(List.class, String.class)));
                            } catch (Exception ex) {
                                LOGGER.warn("Cannot read changed fields for registration edit history entry {}",
                                        entry.getId(), ex);
                                return new RegistrationEditHistoryEntryResponse(entry.getId(), entry.getChangedAt(),
                                        entry.getActorUsername(), List.of());
                            }
                        })
                        .toList()
        );
    }

    public List<RegistrationSummaryResponse> getAll() {
        return repository.findAll(Sort.by(Sort.Direction.DESC, "createdAt"))
                .stream()
                .map(this::toSummary)
                .toList();
    }

    public RegistrationSummaryResponse updateStatus(String code, StatusUpdateRequest request) {
        String status = request.status() == null ? "" : request.status().trim().toUpperCase();
        String variant = request.notificationVariant();
        if (variant != null && !("WAITLIST".equals(status) && "WAITLIST_NO_DEPOSIT".equals(variant))
                && !("ACCEPTED".equals(status) && "ACCEPTED_AFTER_DEPOSIT".equals(variant))) {
            throw new RegistrationException("INVALID_NOTIFICATION_VARIANT",
                    "Wybrany wariant wiadomości nie pasuje do zmiany statusu.");
        }
        Registration updated = statusService.updateStatus(code, request);
        notificationService.sendStatusUpdate(updated, request.notificationVariant());
        return toSummary(updated);
    }

    private Registration findByCode(String code) {
        return repository.findByRegistrationCode(code)
                .orElseThrow(() -> new RegistrationException("REGISTRATION_NOT_FOUND", "Nie znaleziono zgłoszenia o podanym kodzie."));
    }

    private RegistrationSummaryResponse toSummary(Registration registration) {
        String firstName = null;
        String lastName = null;
        Integer age = null;
        String gender =null;
        String role = null;
        String subrole = null;
        try {
            JsonNode root = objectMapper.readTree(registration.getPayload());
            if (RegistrationType.STAFF.name().equals(registration.getRegistrationType())) {
                role = trimToNull(root.path("role").textValue());
                subrole = trimToNull(root.path("subrole").textValue());
                if (role == null) {
                    role = trimToNull(root.path("staff").path("role").textValue());
                }
                if (subrole == null) {
                    subrole = trimToNull(root.path("staff").path("subrole").textValue());
                }
            }
            JsonNode person = root.path("person");
            firstName = person.path("firstName").textValue();
            lastName = person.path("lastName").textValue();
            gender = person.path("gender").textValue();
            String pesel = person.path("pesel").textValue();
            if (pesel != null && !pesel.isBlank()) {
                age = peselHelper.calculateAge(pesel);
            }
        } catch (Exception ignored) {
            // leave fields null if payload cannot be parsed
        }
        return new RegistrationSummaryResponse(
                registration.getId(),
                registration.getRegistrationCode(),
                registration.getRegistrationType(),
                registration.getTurnusCode(),
                registration.isMinor(),
                registration.getStatus(),
                registration.getRejectionReason(),
                registration.getCreatedAt(),
                firstName,
                lastName,
                age,
                gender,
                role,
                subrole
        );
    }

    private String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    public List<RegistrationSummaryResponse> getParticipants() {
        return repository.findByRegistrationType(RegistrationType.PARTICIPANT.name())
                .stream()
                .map(this::toSummary)
                .toList();
    }

    public List<RegistrationSummaryResponse> getStaff() {
        return repository.findByRegistrationType(RegistrationType.STAFF.name())
                .stream()
                .map(this::toSummary)
                .toList();
    }
}
