package pl.srm.registrationapi.registration.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record StatusUpdateRequest(
        String status,
        String rejectionReason,
        @NotBlank @Size(max = 36) String actorAccountId,
        @NotBlank @Size(max = 64) String actorUsername,
        @Pattern(regexp = "WAITLIST_NO_DEPOSIT|ACCEPTED_AFTER_DEPOSIT") String notificationVariant
) {
    public StatusUpdateRequest(String status, String rejectionReason, String actorAccountId, String actorUsername) {
        this(status, rejectionReason, actorAccountId, actorUsername, null);
    }
}
