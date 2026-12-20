package pl.srm.biuroapi.auth.account;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.HashSet;
import java.util.Optional;
import java.util.Set;

@Repository
public class AccountRepository {
    private static final RowMapper<AccountCredentials> CREDENTIALS = (rs, row) ->
            new AccountCredentials(rs.getString("id"), rs.getString("password_hash"), rs.getBoolean("active"),
                    rs.getBoolean("mfa_enabled"), rs.getString("mfa_secret_enc"),
                    rs.getString("mfa_pending_secret_enc"), rs.getLong("mfa_last_totp_step"), rs.getString("mfa_puk_hash"));
    private static final String CREDENTIAL_FIELDS = "id, password_hash, active, mfa_enabled, mfa_secret_enc, mfa_pending_secret_enc, mfa_last_totp_step, mfa_puk_hash";
    private final JdbcTemplate jdbc;

    public AccountRepository(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    public Optional<AccountCredentials> findByUsername(String username) {
        return jdbc.query("SELECT " + CREDENTIAL_FIELDS + " FROM biuro_account WHERE username = ?",
                CREDENTIALS, username).stream().findFirst();
    }

    public Optional<AccountCredentials> lockById(String id) {
        return jdbc.query("SELECT " + CREDENTIAL_FIELDS + " FROM biuro_account WHERE id = ? FOR UPDATE",
                CREDENTIALS, id).stream().findFirst();
    }

    public Optional<AccountCredentials> lockByUsername(String username) {
        return jdbc.query("SELECT " + CREDENTIAL_FIELDS + " FROM biuro_account WHERE username = ? FOR UPDATE",
                CREDENTIALS, username).stream().findFirst();
    }

    public Optional<AccountCredentials> findById(String id) {
        return jdbc.query("SELECT " + CREDENTIAL_FIELDS + " FROM biuro_account WHERE id = ?", CREDENTIALS, id)
                .stream().findFirst();
    }

    public Optional<AccountPrincipal> findSession(String accountId, String sessionId, Instant now) {
        return jdbc.query("""
                SELECT a.id, a.username, a.display_name, a.password_change_required,
                    (EXISTS (
                        SELECT 1 FROM biuro_account_role ar
                        WHERE ar.account_id = a.id AND ar.role = 'VIEWER'
                    ) AND NOT EXISTS (
                        SELECT 1 FROM biuro_account_audit consent
                        WHERE consent.target_account_id = a.id AND consent.event_type = 'PRIVACY_POLICY_ACCEPTED'
                    )) AS privacy_acknowledgement_required
                FROM biuro_account a JOIN biuro_session s ON s.account_id = a.id
                WHERE a.id = ? AND s.id = ? AND a.active = TRUE AND s.expires_at > ?
                """, (rs, row) -> new AccountPrincipal(rs.getString("id"), rs.getString("username"),
                rs.getString("display_name"), rs.getBoolean("password_change_required"),
                roles(accountId), sessionId, rs.getBoolean("privacy_acknowledgement_required")),
                accountId, sessionId, Timestamp.from(now)).stream().findFirst();
    }

    public boolean hasRole(String accountId, AccountRole role) {
        return Boolean.TRUE.equals(jdbc.queryForObject("SELECT EXISTS(SELECT 1 FROM biuro_account_role WHERE account_id = ? AND role = ?)",
                Boolean.class, accountId, role.name()));
    }

    public boolean privacyPolicyAccepted(String accountId) {
        return Boolean.TRUE.equals(jdbc.queryForObject("SELECT EXISTS(SELECT 1 FROM biuro_account_audit WHERE target_account_id = ? AND event_type = 'PRIVACY_POLICY_ACCEPTED')",
                Boolean.class, accountId));
    }

    private Set<AccountRole> roles(String accountId) {
        return new HashSet<>(jdbc.query("SELECT role FROM biuro_account_role WHERE account_id = ?",
                (rs, row) -> AccountRole.valueOf(rs.getString("role")), accountId));
    }

    public void create(String id, String username, String name, String hash, Set<AccountRole> roles, Instant now, boolean mfaEnabled) {
        jdbc.update("""
                INSERT INTO biuro_account (id, username, display_name, password_hash, active,
                    password_change_required, created_at, mfa_enabled) VALUES (?, ?, ?, ?, TRUE, TRUE, ?, ?)
                """, id, AccountPolicy.username(username), name, hash, Timestamp.from(now), mfaEnabled);
        for (AccountRole role : roles)
            jdbc.update("INSERT INTO biuro_account_role (account_id, role) VALUES (?, ?)", id, role.name());
    }

    public void create(String id, String username, String name, String hash, Set<AccountRole> roles, Instant now) {
        create(id, username, name, hash, roles, now, false);
    }

    public void createSession(String sessionId, String accountId, Instant expiresAt) {
        jdbc.update("INSERT INTO biuro_session (id, account_id, expires_at) VALUES (?, ?, ?)",
                sessionId, accountId, Timestamp.from(expiresAt));
    }

    public void removeExpiredSessions(Instant now) {
        jdbc.update("DELETE FROM biuro_session WHERE expires_at <= ?", Timestamp.from(now));
    }

    public int revokeSession(String accountId, String sessionId) {
        return jdbc.update("DELETE FROM biuro_session WHERE account_id = ? AND id = ?", accountId, sessionId);
    }

    public void revokeAllSessions(String accountId) {
        jdbc.update("DELETE FROM biuro_session WHERE account_id = ?", accountId);
    }

    public void revokeAllTrustedDevices(String accountId) {
        jdbc.update("DELETE FROM biuro_trusted_device WHERE account_id = ?", accountId);
    }

    public void revokeAllMfaChallenges(String accountId) {
        // A pending seed may already have been revealed by /mfa/setup. Do not reuse
        // it after invalidating the challenge that authorized its enrollment.
        jdbc.update("UPDATE biuro_account SET mfa_pending_secret_enc = NULL WHERE id = ?", accountId);
        jdbc.update("DELETE FROM biuro_mfa_challenge WHERE account_id = ?", accountId);
    }

    public void removeExpiredMfaChallenges(Instant now) {
        jdbc.update("DELETE FROM biuro_mfa_challenge WHERE expires_at <= ?", Timestamp.from(now));
    }

    public int trustedDeviceCount(String accountId) {
        return jdbc.queryForObject("SELECT COUNT(*) FROM biuro_trusted_device WHERE account_id = ? AND expires_at > CURRENT_TIMESTAMP(6)", Integer.class, accountId);
    }

    public void clearMfaAfterSettingChange(String accountId) {
        jdbc.update("UPDATE biuro_account SET mfa_secret_enc = NULL, mfa_pending_secret_enc = NULL, mfa_last_totp_step = -1, mfa_puk_hash = NULL WHERE id = ?", accountId);
        revokeAllSessions(accountId);
        revokeAllTrustedDevices(accountId);
        revokeAllMfaChallenges(accountId);
    }

    public void setMfaEnabled(String accountId, boolean enabled) {
        jdbc.update("UPDATE biuro_account SET mfa_enabled = ?, mfa_secret_enc = NULL, mfa_pending_secret_enc = NULL, " +
                "mfa_last_totp_step = -1, mfa_puk_hash = NULL, version = version + 1 WHERE id = ?", enabled, accountId);
        revokeAllSessions(accountId);
        revokeAllTrustedDevices(accountId);
        revokeAllMfaChallenges(accountId);
    }

    public void resetMfaEnrollment(String accountId) {
        jdbc.update("UPDATE biuro_account SET mfa_secret_enc = NULL, mfa_pending_secret_enc = NULL, " +
                "mfa_last_totp_step = -1, mfa_puk_hash = NULL, version = version + 1 WHERE id = ?", accountId);
        revokeAllSessions(accountId);
        revokeAllTrustedDevices(accountId);
        revokeAllMfaChallenges(accountId);
    }

    public void changePassword(String accountId, String hash) {
        jdbc.update("UPDATE biuro_account SET password_hash = ?, password_change_required = FALSE, version = version + 1 WHERE id = ?",
                hash, accountId);
        jdbc.update("DELETE FROM biuro_session WHERE account_id = ?", accountId);
        revokeAllTrustedDevices(accountId);
        revokeAllMfaChallenges(accountId);
    }

    public boolean lockSetupAndNeedsAccount() {
        boolean completed = Boolean.TRUE.equals(jdbc.queryForObject(
                "SELECT completed FROM biuro_account_setup WHERE id = 1 FOR UPDATE", Boolean.class));
        return !completed && jdbc.queryForObject("SELECT COUNT(*) FROM biuro_account", Long.class) == 0;
    }

    public void completeSetup() {
        jdbc.update("UPDATE biuro_account_setup SET completed = TRUE WHERE id = 1");
    }
}
