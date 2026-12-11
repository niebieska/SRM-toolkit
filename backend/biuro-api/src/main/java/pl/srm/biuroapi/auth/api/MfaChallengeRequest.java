package pl.srm.biuroapi.auth.api;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record MfaChallengeRequest(@NotBlank @Size(max = 100) String challengeToken,
                                  @Size(max = 100) String code,
                                  @Size(max = 100) String recoveryCode) {}
