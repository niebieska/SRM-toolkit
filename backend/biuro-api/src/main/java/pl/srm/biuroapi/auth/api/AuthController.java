package pl.srm.biuroapi.auth.api;

import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.http.HttpStatus;
import org.springframework.dao.DataAccessException;
import org.springframework.transaction.TransactionException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.ResponseCookie;
import org.springframework.beans.factory.annotation.Value;
import java.time.Duration;
import pl.srm.biuroapi.auth.service.AuthOutcome;
import pl.srm.biuroapi.auth.account.AccountPrincipal;
import pl.srm.biuroapi.auth.service.AuthService;
import pl.srm.biuroapi.common.api.ApiError;

@RestController
@RequestMapping("/api/auth")
public class AuthController {
    private static final Logger log = LoggerFactory.getLogger(AuthController.class);
    private static final String TRUST_COOKIE = "SRM_BIURO_TRUST";
    private final AuthService authService;
    private final boolean secureCookies;

    public AuthController(AuthService authService,
            @Value("${biuro.mfa.cookie-secure:true}") boolean secureCookies) {
        this.authService = authService; this.secureCookies = secureCookies;
    }

    @PostMapping("/login")
    public LoginResponse login(@Valid @RequestBody LoginRequest request, HttpServletRequest httpRequest,
                               HttpServletResponse response) {
        AuthOutcome outcome = authService.login(request.username(), request.password(), cookie(httpRequest));
        applyCookie(response, outcome);
        return outcome.response();
    }

    @PostMapping("/mfa/setup")
    public pl.srm.biuroapi.auth.service.MfaService.Setup setup(@Valid @RequestBody MfaChallengeRequest request) {
        return authService.setupMfa(request.challengeToken());
    }

    @PostMapping("/mfa/verify")
    public LoginResponse verify(@Valid @RequestBody MfaChallengeRequest request, HttpServletRequest httpRequest,
                                HttpServletResponse response) {
        AuthOutcome outcome = authService.verifyMfa(request.challengeToken(), request.code(), cookie(httpRequest),
                httpRequest.getHeader("User-Agent"));
        applyCookie(response, outcome);
        return outcome.response();
    }

    @PostMapping("/mfa/recover")
    public LoginResponse recover(@Valid @RequestBody MfaChallengeRequest request, HttpServletResponse response) {
        AuthOutcome outcome = authService.recoverMfa(request.challengeToken(), request.recoveryCode());
        applyCookie(response, outcome);
        return outcome.response();
    }

    private String cookie(HttpServletRequest request) {
        Cookie[] cookies = request.getCookies();
        if (cookies == null) return null;
        for (Cookie cookie : cookies) if (TRUST_COOKIE.equals(cookie.getName())) return cookie.getValue();
        return null;
    }

    private void applyCookie(HttpServletResponse response, AuthOutcome outcome) {
        if (outcome.trustedDeviceToken() != null) {
            response.addHeader("Set-Cookie", ResponseCookie.from(TRUST_COOKIE, outcome.trustedDeviceToken())
                    .httpOnly(true).secure(secureCookies).sameSite("Strict").path("/api/auth")
                    .maxAge(Duration.ofDays(7)).build().toString());
        } else if (outcome.clearTrustedDevice()) {
            response.addHeader("Set-Cookie", ResponseCookie.from(TRUST_COOKIE, "").httpOnly(true)
                    .secure(secureCookies).sameSite("Strict").path("/api/auth").maxAge(Duration.ZERO).build().toString());
        }
    }

    @GetMapping("/me")
    public LoginResponse.User me(@AuthenticationPrincipal AccountPrincipal principal) {
        return LoginResponse.User.from(principal);
    }

    @PostMapping("/privacy-policy/accept")
    public LoginResponse.User acceptPrivacyPolicy(@AuthenticationPrincipal AccountPrincipal principal) {
        return authService.acceptPrivacyPolicy(principal);
    }

    @PostMapping("/password")
    public LoginResponse changePassword(@AuthenticationPrincipal AccountPrincipal principal,
                                       @Valid @RequestBody ChangePasswordRequest request) {
        return authService.changePassword(principal, request.currentPassword(), request.newPassword());
    }

    @PostMapping("/logout")
    public ResponseEntity<Void> logout(@AuthenticationPrincipal AccountPrincipal principal) {
        authService.logout(principal);
        return ResponseEntity.noContent().build();
    }

    @ExceptionHandler({DataAccessException.class, TransactionException.class})
    public ResponseEntity<ApiError> databaseUnavailable(Exception ex) {
        log.error("Biuro account operation unavailable", ex);
        return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                .body(new ApiError(503, "Usługa jest chwilowo niedostępna. Spróbuj ponownie później."));
    }
}
