package pl.srm.biuroapi.auth.service;

import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import pl.srm.biuroapi.auth.account.AccountCredentials;
import pl.srm.biuroapi.auth.account.AccountAudit;
import pl.srm.biuroapi.auth.account.AccountPolicy;
import pl.srm.biuroapi.auth.account.AccountPrincipal;
import pl.srm.biuroapi.auth.account.AccountRepository;
import pl.srm.biuroapi.auth.account.AccountRole;
import pl.srm.biuroapi.auth.api.LoginResponse;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.util.Optional;
import java.util.UUID;
import java.util.Map;
import org.springframework.beans.factory.annotation.Autowired;

@Service
public class AuthService {
    private final AccountRepository accounts;
    private final PasswordEncoder encoder;
    private final AccountSessions sessions;
    private final Clock clock;
    private final String dummyHash;
    private final AccountAudit audit;
    private final MfaService mfa;

    public AuthService(AccountRepository accounts, PasswordEncoder encoder, AccountSessions sessions, Clock clock, AccountAudit audit) {
        this.accounts = accounts; this.encoder = encoder; this.sessions = sessions; this.clock = clock;
        this.audit = audit; this.mfa = null;
        this.dummyHash = encoder.encode(UUID.randomUUID().toString());
    }

    @Autowired
    public AuthService(AccountRepository accounts, PasswordEncoder encoder, AccountSessions sessions, Clock clock,
                       AccountAudit audit, MfaService mfa) {
        this.accounts = accounts; this.encoder = encoder; this.sessions = sessions; this.clock = clock;
        this.audit = audit; this.mfa = mfa;
        this.dummyHash = encoder.encode(UUID.randomUUID().toString());
    }

    public LoginResponse login(String username, String password) {
        return login(username, password, null).response();
    }

    public AuthOutcome login(String username, String password, String trustedDeviceToken) {
        Optional<AccountCredentials> stored = accounts.findByUsername(AccountPolicy.normalizeUsername(username));
        String hash = stored.map(AccountCredentials::passwordHash).orElse(dummyHash);
        // BCrypt has a 72-byte limit. Oversized input is rejected without invoking it.
        if (password == null || password.getBytes(StandardCharsets.UTF_8).length > 72
                || !encoder.matches(password, hash) || stored.isEmpty() || !stored.get().active()) {
            audit.record(AccountAudit.Event.LOGIN_FAILED, null, stored.map(AccountCredentials::id).orElse(null), Map.of());
            throw invalidLogin();
        }
        sessions.removeExpired();
        if (mfa != null) mfa.removeExpiredChallenges();
        return mfa == null ? AuthOutcome.response(sessions.issueVerified(stored.get()))
                : mfa.afterPassword(stored.get(), trustedDeviceToken);
    }

    public MfaService.Setup setupMfa(String challengeToken) { return mfa.setup(challengeToken); }
    public AuthOutcome verifyMfa(String challengeToken, String code, String previousDeviceToken, String userAgent) {
        return mfa.verify(challengeToken, code, previousDeviceToken, userAgent);
    }
    public AuthOutcome recoverMfa(String challengeToken, String puk) { return mfa.recover(challengeToken, puk); }

    @Transactional(readOnly = true)
    public Optional<AccountPrincipal> authenticate(String accountId, String sessionId) {
        return accounts.findSession(accountId, sessionId, clock.instant());
    }

    @Transactional
    public LoginResponse changePassword(AccountPrincipal principal, String currentPassword, String newPassword) {
        AccountPolicy.password(newPassword);
        AccountCredentials stored = accounts.lockByUsername(principal.username()).orElseThrow(AuthService::invalidLogin);
        // Recheck after obtaining the account lock, so a concurrent reset/logout cannot be bypassed.
        if (accounts.findSession(principal.id(), principal.sessionId(), clock.instant()).isEmpty())
            throw invalidLogin();
        if (currentPassword == null || currentPassword.getBytes(StandardCharsets.UTF_8).length > 72
                || !encoder.matches(currentPassword, stored.passwordHash()))
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Obecne hasło jest nieprawidłowe.");
        if (encoder.matches(newPassword, stored.passwordHash()))
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Nowe hasło musi różnić się od obecnego.");
        String newHash = encoder.encode(newPassword);
        int trustedDevices = accounts.trustedDeviceCount(principal.id());
        accounts.changePassword(principal.id(), newHash);
        if (trustedDevices > 0) audit.record(AccountAudit.Event.MFA_TRUST_REVOKED, principal, principal.id(),
                Map.of("count", trustedDevices, "reason", "PASSWORD_CHANGED"));
        return sessions.issueAfterPasswordChange(new AccountCredentials(principal.id(), newHash, true));
    }

    @Transactional
    public LoginResponse.User acceptPrivacyPolicy(AccountPrincipal principal) {
        accounts.lockById(principal.id()).orElseThrow(AuthService::invalidLogin);
        if (!accounts.hasRole(principal.id(), AccountRole.VIEWER))
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Potwierdzenie jest wymagane wyłącznie dla kont obserwatorów.");
        if (!accounts.privacyPolicyAccepted(principal.id()))
            audit.record(AccountAudit.Event.PRIVACY_POLICY_ACCEPTED, principal, principal.id(),
                    Map.of("policyVersion", "1", "actorDisplayName", principal.displayName()));
        AccountPrincipal current = accounts.findSession(principal.id(), principal.sessionId(), clock.instant())
                .orElseThrow(AuthService::invalidLogin);
        return LoginResponse.User.from(current);
    }

    @Transactional
    public void logout(AccountPrincipal principal) {
        if (accounts.revokeSession(principal.id(), principal.sessionId()) > 0)
            audit.record(AccountAudit.Event.LOGOUT, principal, principal.id(), Map.of());
    }

    private static ResponseStatusException invalidLogin() {
        return new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Nieprawidłowy login lub hasło");
    }
}
