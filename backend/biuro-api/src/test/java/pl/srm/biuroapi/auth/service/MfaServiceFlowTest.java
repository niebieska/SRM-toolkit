package pl.srm.biuroapi.auth.service;

import io.jsonwebtoken.Claims;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.server.ResponseStatusException;
import pl.srm.biuroapi.auth.account.AccountPrincipal;
import pl.srm.biuroapi.auth.account.AccountRepository;
import pl.srm.biuroapi.auth.account.AccountRole;
import pl.srm.biuroapi.auth.api.LoginResponse;
import pl.srm.biuroapi.auth.MfaTestTotp;
import pl.srm.biuroapi.auth.config.JwtConfig;
import pl.srm.biuroapi.auth.management.AccountManagementService;

import java.time.Instant;
import java.sql.Timestamp;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(properties = {
        "turnus.lookup.password=test-lookup-password",
        "registration.api.password=test-service-password",
        "spring.datasource.url=jdbc:h2:mem:mfa-flow;MODE=MariaDB;DB_CLOSE_DELAY=-1",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "biuro.mfa.encryption-key=AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA="
})
class MfaServiceFlowTest {
    private static final String PASSWORD = "Mfa-flow-password-123";

    @Autowired AccountRepository accounts;
    @Autowired PasswordEncoder passwordEncoder;
    @Autowired AuthService auth;
    @Autowired JwtConfig jwt;
    @Autowired JdbcTemplate jdbc;
    @Autowired AccountManagementService accountManagement;
    @Autowired MfaService mfa;

    private String accountId;
    private String username;

    @BeforeEach
    void createMfaAccount() {
        accountId = UUID.randomUUID().toString();
        username = "mfa." + accountId.substring(0, 8);
        accounts.create(accountId, username, "MFA test", passwordEncoder.encode(PASSWORD),
                Set.of(AccountRole.OPERATOR), Instant.now(), true);
    }

    @Test
    void enrollmentIssuesAUsableSessionAndRejectsTotpReplay() throws Exception {
        LoginResponse passwordResult = auth.login(username, PASSWORD, null).response();
        assertNull(passwordResult.token());
        assertTrue(passwordResult.enrollmentRequired());

        var setup = auth.setupMfa(passwordResult.challengeToken());
        assertTrue(setup.otpauthUri().contains(setup.secret()));
        String code = MfaTestTotp.code(setup.secret(), Instant.now());
        LoginResponse completed = auth.verifyMfa(passwordResult.challengeToken(), code, null, "Test Browser").response();

        assertNotNull(completed.token());
        assertNotNull(completed.recoveryCode());
        assertEquals(32, completed.recoveryCode().length());
        Claims claims = jwt.parseClaims(completed.token());
        assertTrue(auth.authenticate(claims.getSubject(), claims.getId()).isPresent(),
                "Enrollment must issue a usable authenticated session");

        LoginResponse nextChallenge = auth.login(username, PASSWORD, null).response();
        assertFalse(nextChallenge.enrollmentRequired());
        var replay = assertThrows(ResponseStatusException.class,
                () -> auth.verifyMfa(nextChallenge.challengeToken(), code, null, "Test Browser"));
        assertEquals(401, replay.getStatusCode().value());
    }

    @Test
    void recoveryCodeIsOneTimeAndResetsEnrollment() throws Exception {
        LoginResponse initial = auth.login(username, PASSWORD, null).response();
        var setup = auth.setupMfa(initial.challengeToken());
        LoginResponse enrolled = auth.verifyMfa(initial.challengeToken(), MfaTestTotp.code(setup.secret(), Instant.now()),
                null, "Test Browser").response();
        assertNotNull(enrolled.recoveryCode());

        LoginResponse challenge = auth.login(username, PASSWORD, null).response();
        LoginResponse recovered = auth.recoverMfa(challenge.challengeToken(), enrolled.recoveryCode()).response();
        assertNull(recovered.token());
        assertTrue(recovered.enrollmentRequired(), "Recovery requires the user to enroll a new authenticator");

        var replay = assertThrows(ResponseStatusException.class,
                () -> auth.recoverMfa(recovered.challengeToken(), enrolled.recoveryCode()));
        assertEquals(401, replay.getStatusCode().value());
        assertEquals(0, jdbc.queryForObject("SELECT COUNT(*) FROM biuro_trusted_device WHERE account_id = ?",
                Integer.class, accountId));
    }

    @Test
    void trustedDeviceSkipsMfaOnlyForItsAccount() throws Exception {
        LoginResponse initial = auth.login(username, PASSWORD, null).response();
        var setup = auth.setupMfa(initial.challengeToken());
        var enrolledOutcome = auth.verifyMfa(initial.challengeToken(), MfaTestTotp.code(setup.secret(), Instant.now()),
                null, "Mozilla/5.0 Chrome/131.0");
        LoginResponse enrolled = enrolledOutcome.response();
        String deviceToken = enrolledOutcome.trustedDeviceToken();
        String trustedToken = jdbc.queryForObject("SELECT token_hash FROM biuro_trusted_device WHERE account_id = ?",
                String.class, accountId);
        assertNotNull(enrolled.token());
        assertNotNull(trustedToken);
        assertNotNull(deviceToken);
        assertNotEquals(deviceToken, trustedToken,
                "Only a hash of the browser cookie should be persisted");

        var trustedLogin = auth.login(username, PASSWORD, deviceToken).response();
        assertNotNull(trustedLogin.token());
        assertNull(trustedLogin.challengeToken());

        String otherId = UUID.randomUUID().toString();
        String otherUsername = "mfa.other." + otherId.substring(0, 8);
        accounts.create(otherId, otherUsername, "Other MFA account", passwordEncoder.encode(PASSWORD),
                Set.of(AccountRole.OPERATOR), Instant.now(), true);
        MfaCrypto crypto = new MfaCrypto("AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=");
        jdbc.update("UPDATE biuro_account SET mfa_enabled = TRUE, mfa_secret_enc = ? WHERE id = ?",
                crypto.encrypt(crypto.newTotpSecret()), otherId);

        var foreignDeviceLogin = auth.login(otherUsername, PASSWORD, deviceToken).response();
        assertNull(foreignDeviceLogin.token());
        assertNotNull(foreignDeviceLogin.challengeToken(),
                "A trusted-device cookie must not authenticate a different account");
    }

    @Test
    void appliesPerChallengeAndRollingAccountFailureLimits() throws Exception {
        LoginResponse initial = auth.login(username, PASSWORD, null).response();
        var setup = auth.setupMfa(initial.challengeToken());
        auth.verifyMfa(initial.challengeToken(), MfaTestTotp.code(setup.secret(), Instant.now()), null, "Test Browser");

        for (int challengeNumber = 0; challengeNumber < 2; challengeNumber++) {
            LoginResponse challenge = auth.login(username, PASSWORD, null).response();
            int failuresBefore = jdbc.queryForObject("SELECT COUNT(*) FROM biuro_account_audit " +
                    "WHERE target_account_id = ? AND event_type = 'MFA_FAILED'", Integer.class, accountId);
            for (int attempt = 0; attempt < 5; attempt++) {
                var invalid = assertThrows(ResponseStatusException.class,
                        () -> auth.verifyMfa(challenge.challengeToken(), "invalid", null, "Test Browser"));
                assertEquals(401, invalid.getStatusCode().value());
            }
            assertEquals(failuresBefore + 5, jdbc.queryForObject("SELECT COUNT(*) FROM biuro_account_audit " +
                    "WHERE target_account_id = ? AND event_type = 'MFA_FAILED'", Integer.class, accountId));
            var exhausted = assertThrows(ResponseStatusException.class,
                    () -> auth.verifyMfa(challenge.challengeToken(), "invalid", null, "Test Browser"));
            assertEquals(401, exhausted.getStatusCode().value());
            assertEquals(failuresBefore + 5, jdbc.queryForObject("SELECT COUNT(*) FROM biuro_account_audit " +
                    "WHERE target_account_id = ? AND event_type = 'MFA_FAILED'", Integer.class, accountId),
                    "Attempts beyond the per-challenge limit must not be evaluated or counted");
        }

        assertEquals(10, jdbc.queryForObject("SELECT COUNT(*) FROM biuro_account_audit " +
                        "WHERE target_account_id = ? AND event_type = 'MFA_FAILED'", Integer.class, accountId));
        var locked = assertThrows(ResponseStatusException.class, () -> auth.login(username, PASSWORD, null));
        assertEquals(429, locked.getStatusCode().value());
    }

    @Test
    void administratorCanEnableResetAndDisableMfaWithTrustRevocation() {
        AccountPrincipal administrator = createAdministratorSession();
        var target = accountManagement.list(administrator).stream()
                .filter(account -> account.id().equals(accountId)).findFirst().orElseThrow();

        var enabled = accountManagement.update(administrator, accountId, target.version(), target.displayName(),
                true, true, Set.of(AccountRole.OPERATOR), Set.of());
        assertTrue(enabled.mfaEnabled());
        assertFalse(enabled.mfaEnrolled());

        String challengeBeforeMfaReset = auth.login(username, PASSWORD, null).response().challengeToken();
        createActiveMfaArtifacts();
        var reset = accountManagement.resetMfa(administrator, accountId, enabled.version());
        assertTrue(reset.mfaEnabled());
        assertFalse(reset.mfaEnrolled());
        assertMfaArtifactsRevoked();
        var staleSetup = assertThrows(ResponseStatusException.class,
                () -> auth.setupMfa(challengeBeforeMfaReset));
        assertEquals(401, staleSetup.getStatusCode().value());

        createActiveMfaArtifacts();
        var disabled = accountManagement.update(administrator, accountId, reset.version(), reset.displayName(),
                true, false, Set.of(AccountRole.OPERATOR), Set.of());
        assertFalse(disabled.mfaEnabled());
        assertFalse(disabled.mfaEnrolled());
        assertMfaArtifactsRevoked();

        var reenabled = accountManagement.update(administrator, accountId, disabled.version(), disabled.displayName(),
                true, true, Set.of(AccountRole.OPERATOR), Set.of());
        String challengeBeforePasswordReset = auth.login(username, PASSWORD, null).response().challengeToken();
        auth.setupMfa(challengeBeforePasswordReset);
        assertNotNull(jdbc.queryForObject("SELECT mfa_pending_secret_enc FROM biuro_account WHERE id = ?",
                String.class, accountId));
        createActiveMfaArtifacts();
        var passwordReset = accountManagement.resetPassword(administrator, accountId, reenabled.version(),
                "Temporary-reset-password-123");
        assertTrue(passwordReset.mfaEnabled());
        assertNull(jdbc.queryForObject("SELECT mfa_pending_secret_enc FROM biuro_account WHERE id = ?",
                String.class, accountId));
        assertMfaArtifactsRevoked();
        var stalePasswordSetup = assertThrows(ResponseStatusException.class,
                () -> auth.setupMfa(challengeBeforePasswordReset));
        assertEquals(401, stalePasswordSetup.getStatusCode().value());

        String challengeBeforeDeactivation = auth.login(username, "Temporary-reset-password-123", null)
                .response().challengeToken();
        createActiveMfaArtifacts();
        var deactivated = accountManagement.update(administrator, accountId, passwordReset.version(),
                passwordReset.displayName(), false, true, Set.of(AccountRole.OPERATOR), Set.of());
        assertFalse(deactivated.active());
        assertMfaArtifactsRevoked();
        var staleDeactivationSetup = assertThrows(ResponseStatusException.class,
                () -> auth.setupMfa(challengeBeforeDeactivation));
        assertEquals(401, staleDeactivationSetup.getStatusCode().value());
    }

    @Test
    void passwordChangeRevokesOutstandingMfaChallenge() throws Exception {
        var passwordResult = auth.login(username, PASSWORD, null).response();
        var setup = auth.setupMfa(passwordResult.challengeToken());
        LoginResponse enrolled = auth.verifyMfa(passwordResult.challengeToken(),
                MfaTestTotp.code(setup.secret(), Instant.now()), null, "Test Browser").response();
        var principal = auth.authenticate(jwt.parseClaims(enrolled.token()).getSubject(),
                jwt.parseClaims(enrolled.token()).getId()).orElseThrow();
        String oldChallenge = auth.login(username, PASSWORD, null).response().challengeToken();

        auth.changePassword(principal, PASSWORD, "Mfa-flow-password-456");

        assertEquals(0, jdbc.queryForObject("SELECT COUNT(*) FROM biuro_mfa_challenge WHERE account_id = ?",
                Integer.class, accountId));
        var invalid = assertThrows(ResponseStatusException.class,
                () -> auth.verifyMfa(oldChallenge, "000000", null, "Test Browser"));
        assertEquals(401, invalid.getStatusCode().value());
    }

    @Test
    void expiredChallengesAreRemovedBeforeANewLoginChallengeIsCreated() {
        MfaCrypto crypto = new MfaCrypto("AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=");
        String expiredHash = crypto.hash("expired-challenge-token");
        jdbc.update("INSERT INTO biuro_mfa_challenge (challenge_hash, account_id, expires_at, failed_attempts, created_at) " +
                        "VALUES (?, ?, ?, 0, ?)", expiredHash, accountId,
                Timestamp.from(Instant.now().minusSeconds(1)), Timestamp.from(Instant.now().minusSeconds(10)));

        LoginResponse login = auth.login(username, PASSWORD, null).response();

        assertNotNull(login.challengeToken());
        assertEquals(0, jdbc.queryForObject("SELECT COUNT(*) FROM biuro_mfa_challenge WHERE challenge_hash = ?",
                Integer.class, expiredHash));
        assertEquals(1, jdbc.queryForObject("SELECT COUNT(*) FROM biuro_mfa_challenge WHERE account_id = ?",
                Integer.class, accountId));
    }

    @Test
    void revokingChallengesClearsPendingSeedButPreservesEnrolledSecret() {
        String enrolledSecret = "already-enrolled-secret";
        jdbc.update("UPDATE biuro_account SET mfa_secret_enc = ?, mfa_pending_secret_enc = ? WHERE id = ?",
                enrolledSecret, "unconfirmed-secret", accountId);
        String challengeHash = new MfaCrypto("AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=")
                .hash("challenge-to-revoke");
        jdbc.update("INSERT INTO biuro_mfa_challenge (challenge_hash, account_id, expires_at, failed_attempts, created_at) " +
                        "VALUES (?, ?, ?, 0, ?)", challengeHash, accountId,
                Timestamp.from(Instant.now().plusSeconds(300)), Timestamp.from(Instant.now()));

        accounts.revokeAllMfaChallenges(accountId);

        assertNull(jdbc.queryForObject("SELECT mfa_pending_secret_enc FROM biuro_account WHERE id = ?",
                String.class, accountId));
        assertEquals(enrolledSecret, jdbc.queryForObject("SELECT mfa_secret_enc FROM biuro_account WHERE id = ?",
                String.class, accountId));
        assertEquals(0, jdbc.queryForObject("SELECT COUNT(*) FROM biuro_mfa_challenge WHERE challenge_hash = ?",
                Integer.class, challengeHash));
    }

    @Test
    void afterPasswordReloadsLockedAccountStateBeforeChoosingMfaPath() {
        var verifiedBeforeMfaWasEnabled = accounts.findByUsername(username).orElseThrow();
        MfaCrypto crypto = new MfaCrypto("AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=");
        jdbc.update("UPDATE biuro_account SET mfa_enabled = TRUE, mfa_secret_enc = ? WHERE id = ?",
                crypto.encrypt(crypto.newTotpSecret()), accountId);

        LoginResponse result = mfa.afterPassword(verifiedBeforeMfaWasEnabled, null).response();
        assertNull(result.token(), "A stale no-MFA credential snapshot must not issue a session");
        assertNotNull(result.challengeToken());

        jdbc.update("UPDATE biuro_account SET active = FALSE WHERE id = ?", accountId);
        var disabled = assertThrows(ResponseStatusException.class,
                () -> mfa.afterPassword(verifiedBeforeMfaWasEnabled, null));
        assertEquals(401, disabled.getStatusCode().value());
    }

    @Test
    void decryptionFailureReturnsServiceUnavailableInsteadOfInternalError() {
        MfaCrypto wrongKey = new MfaCrypto("BBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBB=");
        jdbc.update("UPDATE biuro_account SET mfa_enabled = TRUE, mfa_secret_enc = ? WHERE id = ?",
                wrongKey.encrypt(wrongKey.newTotpSecret()), accountId);
        LoginResponse challenge = auth.login(username, PASSWORD, null).response();

        var unavailable = assertThrows(ResponseStatusException.class,
                () -> auth.verifyMfa(challenge.challengeToken(), "123456", null, "Test Browser"));

        assertEquals(503, unavailable.getStatusCode().value());
        assertTrue(unavailable.getReason().contains("konfigurację szyfrowania"));
        assertFalse(unavailable.getReason().contains("Unable to decrypt"));
    }

    @Test
    void accountFailureLimitIsSerializedAcrossConcurrentChallengeVerifications() throws Exception {
        LoginResponse initial = auth.login(username, PASSWORD, null).response();
        var setup = auth.setupMfa(initial.challengeToken());
        auth.verifyMfa(initial.challengeToken(), MfaTestTotp.code(setup.secret(), Instant.now()), null, "Test Browser");

        LoginResponse first = auth.login(username, PASSWORD, null).response();
        LoginResponse second = auth.login(username, PASSWORD, null).response();
        LoginResponse third = auth.login(username, PASSWORD, null).response();
        for (int attempt = 0; attempt < 5; attempt++) {
            var invalid = assertThrows(ResponseStatusException.class,
                    () -> auth.verifyMfa(first.challengeToken(), "invalid", null, "Test Browser"));
            assertEquals(401, invalid.getStatusCode().value());
        }
        for (int attempt = 0; attempt < 4; attempt++) {
            var invalid = assertThrows(ResponseStatusException.class,
                    () -> auth.verifyMfa(second.challengeToken(), "invalid", null, "Test Browser"));
            assertEquals(401, invalid.getStatusCode().value());
        }

        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);
        try (ExecutorService executor = Executors.newFixedThreadPool(2)) {
            var attemptOne = executor.submit(() -> verifyInvalidAfterBarrier(third.challengeToken(), ready, start));
            var attemptTwo = executor.submit(() -> verifyInvalidAfterBarrier(third.challengeToken(), ready, start));
            assertTrue(ready.await(5, TimeUnit.SECONDS), "Both verification attempts should be ready");
            start.countDown();
            int resultOne = attemptOne.get(10, TimeUnit.SECONDS);
            int resultTwo = attemptTwo.get(10, TimeUnit.SECONDS);
            assertTrue((resultOne == 401 && resultTwo == 429) || (resultOne == 429 && resultTwo == 401),
                    "Only one simultaneous request may consume the tenth failure; the other must be rate limited");
        }

        assertEquals(10, jdbc.queryForObject("SELECT COUNT(*) FROM biuro_account_audit " +
                "WHERE target_account_id = ? AND event_type = 'MFA_FAILED' AND occurred_at > ?", Integer.class,
                accountId, Timestamp.from(Instant.now().minusSeconds(15 * 60))));
    }

    private int verifyInvalidAfterBarrier(String challenge, CountDownLatch ready, CountDownLatch start) throws InterruptedException {
        ready.countDown();
        if (!start.await(5, TimeUnit.SECONDS)) throw new IllegalStateException("Timed out waiting to start verification");
        try {
            auth.verifyMfa(challenge, "invalid", null, "Test Browser");
            return 200;
        } catch (ResponseStatusException exception) {
            return exception.getStatusCode().value();
        }
    }

    private void createActiveMfaArtifacts() {
        Instant now = Instant.now();
        MfaCrypto crypto = new MfaCrypto("AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=");
        accounts.createSession(UUID.randomUUID().toString(), accountId, now.plusSeconds(3600));
        jdbc.update("INSERT INTO biuro_trusted_device (id, account_id, token_hash, created_at, expires_at, last_used_at) " +
                        "VALUES (?, ?, ?, ?, ?, ?)", UUID.randomUUID().toString(), accountId,
                crypto.hash(UUID.randomUUID().toString()), Timestamp.from(now),
                Timestamp.from(now.plusSeconds(3600)), Timestamp.from(now));
        jdbc.update("INSERT INTO biuro_mfa_challenge (challenge_hash, account_id, expires_at, failed_attempts, created_at) " +
                        "VALUES (?, ?, ?, 0, ?)", crypto.hash(UUID.randomUUID().toString()),
                accountId, Timestamp.from(now.plusSeconds(300)), Timestamp.from(now));
    }

    private void assertMfaArtifactsRevoked() {
        assertEquals(0, jdbc.queryForObject("SELECT COUNT(*) FROM biuro_session WHERE account_id = ?", Integer.class, accountId));
        assertEquals(0, jdbc.queryForObject("SELECT COUNT(*) FROM biuro_trusted_device WHERE account_id = ?", Integer.class, accountId));
        assertEquals(0, jdbc.queryForObject("SELECT COUNT(*) FROM biuro_mfa_challenge WHERE account_id = ?", Integer.class, accountId));
    }

    private AccountPrincipal createAdministratorSession() {
        String id = UUID.randomUUID().toString();
        String adminName = "mfa.admin." + id.substring(0, 8);
        accounts.create(id, adminName, "MFA administrator", passwordEncoder.encode(PASSWORD),
                Set.of(AccountRole.SYS_ADMIN), Instant.now(), false);
        jdbc.update("UPDATE biuro_account SET password_change_required = FALSE WHERE id = ?", id);
        LoginResponse login = auth.login(adminName, PASSWORD, null).response();
        Claims claims = jwt.parseClaims(login.token());
        return auth.authenticate(claims.getSubject(), claims.getId()).orElseThrow();
    }

}
