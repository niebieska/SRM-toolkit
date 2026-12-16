package pl.srm.biuroapi.auth.management;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import pl.srm.biuroapi.auth.account.AccountPrincipal;
import pl.srm.biuroapi.auth.account.AccountRepository;
import pl.srm.biuroapi.auth.account.AccountRole;
import pl.srm.biuroapi.auth.service.MfaCrypto;
import pl.srm.biuroapi.auth.service.MfaService;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(properties = {
        "turnus.lookup.password=test-lookup-password",
        "registration.api.password=test-service-password",
        "spring.datasource.url=jdbc:h2:mem:mfa-reset-no-key;MODE=MariaDB;DB_CLOSE_DELAY=-1",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "biuro.mfa.encryption-key="
})
class AccountMfaResetWithoutEncryptionKeyTest {
    @Autowired AccountRepository accounts;
    @Autowired AccountManagementService management;
    @Autowired PasswordEncoder passwords;
    @Autowired JdbcTemplate jdbc;
    @Autowired MfaService mfa;

    private String adminId;
    private String targetId;
    private AccountPrincipal admin;

    @BeforeEach
    void createAccounts() {
        adminId = UUID.randomUUID().toString();
        targetId = UUID.randomUUID().toString();
        Instant now = Instant.now();
        accounts.create(adminId, "reset.admin." + adminId.substring(0, 8), "Admin",
                passwords.encode("Admin-password-123"), Set.of(AccountRole.SYS_ADMIN), now, false);
        accounts.create(targetId, "reset.user." + targetId.substring(0, 8), "Target",
                passwords.encode("Target-password-123"), Set.of(AccountRole.OPERATOR), now, true);
        jdbc.update("UPDATE biuro_account SET password_change_required = FALSE WHERE id = ?", adminId);
        jdbc.update("UPDATE biuro_account SET password_change_required = FALSE, mfa_secret_enc = 'old-key-ciphertext' WHERE id = ?",
                targetId);
        String sessionId = UUID.randomUUID().toString();
        accounts.createSession(sessionId, adminId, now.plusSeconds(3600));
        admin = new AccountPrincipal(adminId, "reset.admin." + adminId.substring(0, 8), "Admin", false,
                Set.of(AccountRole.SYS_ADMIN), sessionId);
    }

    @Test
    void administratorCanResetMfaWhenEncryptionKeyIsUnavailable() {
        AccountView before = management.list(admin).stream()
                .filter(account -> account.id().equals(targetId)).findFirst().orElseThrow();

        AccountView reset = management.resetMfa(admin, targetId, before.version());

        assertTrue(reset.mfaEnabled());
        assertFalse(reset.mfaEnrolled());
        assertNull(jdbc.queryForObject("SELECT mfa_secret_enc FROM biuro_account WHERE id = ?", String.class, targetId));
    }

    @Test
    void recoveryCodeIsNotConsumedWhenEncryptionKeyIsUnavailable() {
        String recoveryCode = "test-one-time-recovery-code";
        String recoveryHash = new MfaCrypto("").hash(recoveryCode);
        jdbc.update("UPDATE biuro_account SET mfa_puk_hash = ? WHERE id = ?", recoveryHash, targetId);
        String challengeToken = UUID.randomUUID().toString();
        Instant now = Instant.now();
        jdbc.update("INSERT INTO biuro_mfa_challenge (challenge_hash, account_id, expires_at, failed_attempts, created_at) " +
                "VALUES (?, ?, ?, 0, ?)", new MfaCrypto("").hash(challengeToken), targetId,
                Timestamp.from(now.plusSeconds(300)), Timestamp.from(now));

        var unavailable = assertThrows(org.springframework.web.server.ResponseStatusException.class,
                () -> mfa.recover(challengeToken, recoveryCode));

        assertEquals(503, unavailable.getStatusCode().value());
        assertEquals(recoveryHash, jdbc.queryForObject("SELECT mfa_puk_hash FROM biuro_account WHERE id = ?", String.class, targetId));
        assertEquals("old-key-ciphertext", jdbc.queryForObject("SELECT mfa_secret_enc FROM biuro_account WHERE id = ?", String.class, targetId));
        assertEquals(1, jdbc.queryForObject("SELECT COUNT(*) FROM biuro_mfa_challenge WHERE account_id = ?", Integer.class, targetId));
    }
}
