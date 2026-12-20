package pl.srm.biuroapi.auth.service;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import pl.srm.biuroapi.auth.account.AccountAudit;
import pl.srm.biuroapi.auth.account.AccountCredentials;
import pl.srm.biuroapi.auth.account.AccountRepository;
import pl.srm.biuroapi.auth.api.LoginResponse;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.util.Map;
import java.util.UUID;

@Service
public class MfaService {
    public record Setup(String secret, String otpauthUri) {}
    private record Challenge(String accountId, int failedAttempts) {}
    private static final int TRUSTED_DAYS = 7;
    private final JdbcTemplate jdbc;
    private final AccountRepository accounts;
    private final AccountSessions sessions;
    private final MfaCrypto crypto;
    private final AccountAudit audit;
    private final Clock clock;

    public MfaService(JdbcTemplate jdbc, AccountRepository accounts, AccountSessions sessions, MfaCrypto crypto,
                      AccountAudit audit, Clock clock) {
        this.jdbc = jdbc; this.accounts = accounts; this.sessions = sessions; this.crypto = crypto;
        this.audit = audit; this.clock = clock;
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void removeExpiredChallenges() {
        // Commit the range delete before a login locks an account or inserts a
        // challenge, matching the separate expired-session cleanup transaction.
        accounts.removeExpiredMfaChallenges(clock.instant());
    }

    @Transactional
    public AuthOutcome afterPassword(AccountCredentials credentials, String deviceToken) {
        // Lock and reload before deciding whether MFA is required. Account settings,
        // password resets and deactivation all use this same account row lock.
        AccountCredentials current = accounts.lockById(credentials.id()).orElseThrow(MfaService::invalidLogin);
        if (!current.active() || !current.passwordHash().equals(credentials.passwordHash()))
            throw invalidLogin();
        if (!current.mfaEnabled()) return AuthOutcome.response(sessions.issueVerified(current));
        requireEncryptionKey();
        enforceAccountFailureLimit(current.id());
        if (current.mfaSecretEnc() == null)
            return AuthOutcome.response(LoginResponse.challenge(createChallenge(current.id()), true));
        if (isTrusted(current.id(), deviceToken)) return AuthOutcome.response(sessions.issueVerified(current));
        return AuthOutcome.response(LoginResponse.challenge(createChallenge(current.id()), false));
    }

    @Transactional
    public Setup setup(String challengeToken) {
        requireEncryptionKey();
        AccountCredentials account = lockAccountAndChallenge(challengeToken);
        if (!account.active() || !account.mfaEnabled() || account.mfaSecretEnc() != null)
            throw invalidChallenge();
        String secret = account.mfaPendingSecretEnc() == null ? crypto.newTotpSecret() : decryptSecret(account.mfaPendingSecretEnc());
        if (account.mfaPendingSecretEnc() == null) {
            jdbc.update("UPDATE biuro_account SET mfa_pending_secret_enc = ? WHERE id = ?", crypto.encrypt(secret), account.id());
            audit.record(AccountAudit.Event.MFA_ENROLLMENT_STARTED, null, account.id(), Map.of());
        }
        return new Setup(secret, crypto.otpauthUri(username(account.id()), secret));
    }

    @Transactional(noRollbackFor = InvalidMfaException.class)
    public AuthOutcome verify(String challengeToken, String code, String previousDeviceToken, String userAgent) {
        AccountCredentials account = lockAccountAndChallenge(challengeToken);
        if (!account.active() || !account.mfaEnabled()) throw invalidChallenge();
        requireEncryptionKey();
        enforceAccountFailureLimit(account.id());
        boolean enrolling = account.mfaSecretEnc() == null;
        String encrypted = enrolling ? account.mfaPendingSecretEnc() : account.mfaSecretEnc();
        if (encrypted == null) throw invalidChallenge();
        String secret = decryptSecret(encrypted);
        long step = crypto.matchingTotpStep(secret, code, clock.instant());
        if (step <= account.lastTotpStep()) {
            failedAttempt(challengeToken);
            audit.record(AccountAudit.Event.MFA_FAILED, null, account.id(), Map.of());
            throw invalidCode();
        }
        String recoveryCode = null;
        if (enrolling) {
            recoveryCode = crypto.newRecoveryCode();
            jdbc.update("UPDATE biuro_account SET mfa_secret_enc = ?, mfa_pending_secret_enc = NULL, mfa_last_totp_step = ?, mfa_puk_hash = ?, version = version + 1 WHERE id = ?",
                    encrypted, step, crypto.hash(recoveryCode), account.id());
            audit.record(AccountAudit.Event.MFA_ENROLLED, null, account.id(), Map.of());
        } else {
            jdbc.update("UPDATE biuro_account SET mfa_last_totp_step = ? WHERE id = ?", step, account.id());
            audit.record(AccountAudit.Event.MFA_SUCCEEDED, null, account.id(), Map.of());
        }
        consumeChallenge(challengeToken);
        String newDeviceToken = trust(account.id(), previousDeviceToken, userAgent);
        LoginResponse response = sessions.issueVerified(account);
        if (recoveryCode != null) response = response.withRecoveryCode(recoveryCode);
        return new AuthOutcome(response, newDeviceToken, false);
    }

    @Transactional(noRollbackFor = InvalidMfaException.class)
    public AuthOutcome recover(String challengeToken, String recoveryCode) {
        AccountCredentials account = lockAccountAndChallenge(challengeToken);
        if (!account.active() || !account.mfaEnabled()) throw invalidChallenge();
        enforceAccountFailureLimit(account.id());
        if (account.mfaSecretEnc() == null || account.mfaPukHash() == null
                || recoveryCode == null || !java.security.MessageDigest.isEqual(
                account.mfaPukHash().getBytes(java.nio.charset.StandardCharsets.US_ASCII),
                crypto.hash(recoveryCode).getBytes(java.nio.charset.StandardCharsets.US_ASCII))) {
            failedAttempt(challengeToken);
            audit.record(AccountAudit.Event.MFA_FAILED, null, account.id(), Map.of("method", "PUK"));
            throw invalidCode();
        }
        requireEncryptionKey();
        int trustedDevices = accounts.trustedDeviceCount(account.id());
        accounts.resetMfaEnrollment(account.id());
        consumeChallenge(challengeToken);
        String newChallenge = createChallenge(account.id());
        audit.record(AccountAudit.Event.MFA_PUK_USED, null, account.id(), Map.of());
        audit.record(AccountAudit.Event.MFA_ENROLLMENT_RESET, null, account.id(), Map.of("reason", "PUK"));
        if (trustedDevices > 0) audit.record(AccountAudit.Event.MFA_TRUST_REVOKED, null, account.id(),
                Map.of("count", trustedDevices, "reason", "PUK"));
        return new AuthOutcome(LoginResponse.challenge(newChallenge, true), null, true);
    }

    @Transactional
    public boolean isTrusted(String accountId, String token) {
        jdbc.update("DELETE FROM biuro_trusted_device WHERE expires_at <= ?", Timestamp.from(clock.instant()));
        if (token == null || token.length() > 100) return false;
        String hash = crypto.hash(token);
        var rows = jdbc.query("SELECT id FROM biuro_trusted_device WHERE account_id = ? AND token_hash = ? AND expires_at > ?",
                (rs, row) -> rs.getString("id"), accountId, hash, Timestamp.from(clock.instant()));
        if (rows.isEmpty()) return false;
        jdbc.update("UPDATE biuro_trusted_device SET last_used_at = ? WHERE id = ?",
                Timestamp.from(clock.instant()), rows.getFirst());
        return true;
    }

    private String trust(String accountId, String previousToken, String userAgent) {
        if (previousToken != null && previousToken.length() <= 100)
            jdbc.update("DELETE FROM biuro_trusted_device WHERE account_id = ? AND token_hash = ?", accountId, crypto.hash(previousToken));
        byte[] random = new byte[32]; new java.security.SecureRandom().nextBytes(random);
        String token = java.util.Base64.getUrlEncoder().withoutPadding().encodeToString(random);
        var now = clock.instant();
        String deviceId = UUID.randomUUID().toString();
        jdbc.update("INSERT INTO biuro_trusted_device (id, account_id, token_hash, created_at, expires_at, last_used_at) VALUES (?, ?, ?, ?, ?, ?)",
                deviceId, accountId, crypto.hash(token), Timestamp.from(now),
                Timestamp.from(now.plus(Duration.ofDays(TRUSTED_DAYS))), Timestamp.from(now));
        var details = new java.util.HashMap<String, Object>();
        details.put("expiresAt", now.plus(Duration.ofDays(TRUSTED_DAYS)).toString());
        String browser = ClientBrowser.label(userAgent);
        if (browser != null) details.put("browser", browser);
        audit.record(AccountAudit.Event.MFA_DEVICE_TRUSTED, null, accountId, details);
        return token;
    }

    private String createChallenge(String accountId) {
        byte[] random = new byte[32]; new java.security.SecureRandom().nextBytes(random);
        String token = java.util.Base64.getUrlEncoder().withoutPadding().encodeToString(random);
        var now = clock.instant();
        jdbc.update("INSERT INTO biuro_mfa_challenge (challenge_hash, account_id, expires_at, failed_attempts, created_at) VALUES (?, ?, ?, 0, ?)",
                crypto.hash(token), accountId, Timestamp.from(now.plus(Duration.ofMinutes(5))), Timestamp.from(now));
        return token;
    }

    private Challenge lockChallenge(String token) {
        var rows = jdbc.query("SELECT account_id, failed_attempts FROM biuro_mfa_challenge WHERE challenge_hash = ? AND expires_at > ? FOR UPDATE",
                (rs, row) -> new Challenge(rs.getString("account_id"), rs.getInt("failed_attempts")),
                crypto.hash(token), Timestamp.from(clock.instant()));
        if (rows.isEmpty() || rows.getFirst().failedAttempts() >= 5) throw invalidChallenge();
        return rows.getFirst();
    }

    private AccountCredentials lockAccountAndChallenge(String token) {
        if (token == null || token.length() > 100) throw invalidChallenge();
        var accountIds = jdbc.query("SELECT account_id FROM biuro_mfa_challenge WHERE challenge_hash = ? AND expires_at > ? AND failed_attempts < 5",
                (rs, row) -> rs.getString("account_id"), crypto.hash(token), Timestamp.from(clock.instant()));
        if (accountIds.isEmpty()) throw invalidChallenge();
        AccountCredentials account = accounts.lockById(accountIds.getFirst()).orElseThrow(MfaService::invalidChallenge);
        Challenge challenge = lockChallenge(token);
        if (!account.id().equals(challenge.accountId())) throw invalidChallenge();
        return account;
    }

    private void failedAttempt(String token) {
        jdbc.update("UPDATE biuro_mfa_challenge SET failed_attempts = failed_attempts + 1 WHERE challenge_hash = ?", crypto.hash(token));
    }

    private void consumeChallenge(String token) {
        jdbc.update("DELETE FROM biuro_mfa_challenge WHERE challenge_hash = ?", crypto.hash(token));
    }

    private String username(String accountId) {
        return jdbc.queryForObject("SELECT username FROM biuro_account WHERE id = ?", String.class, accountId);
    }

    private static ResponseStatusException invalidChallenge() {
        return new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Wyzwanie MFA wygasło. Zaloguj się ponownie.");
    }
    private static ResponseStatusException invalidLogin() {
        return new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Nieprawidłowy login lub hasło");
    }
    public void requireEncryptionKey() {
        if (!crypto.configured()) throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                "MFA jest niedostępne. Administrator musi uzupełnić konfigurację szyfrowania.");
    }
    private void enforceAccountFailureLimit(String accountId) {
        // Callers hold the account row lock. Use a locking/current read so a transaction
        // waiting on that lock sees failures committed by the preceding challenge. Ten
        // rows are enough to decide the limit and keep the query and row locks bounded.
        int failures = jdbc.query("SELECT id FROM biuro_account_audit WHERE target_account_id = ? " +
                        "AND event_type = 'MFA_FAILED' AND occurred_at > ? LIMIT 10 FOR UPDATE",
                (rs, row) -> rs.getLong("id"), accountId,
                Timestamp.from(clock.instant().minus(Duration.ofMinutes(15)))).size();
        if (failures >= 10)
            throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS,
                    "Zbyt wiele nieudanych prób MFA. Spróbuj ponownie za 15 minut.");
    }
    private String decryptSecret(String encrypted) {
        try {
            return crypto.decrypt(encrypted);
        } catch (IllegalStateException ex) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                    "MFA jest niedostępne. Administrator musi sprawdzić konfigurację szyfrowania.");
        }
    }
    private static ResponseStatusException invalidCode() {
        return new InvalidMfaException();
    }
    public static final class InvalidMfaException extends ResponseStatusException {
        public InvalidMfaException() { super(HttpStatus.UNAUTHORIZED, "Nieprawidłowy kod MFA."); }
    }
}
