ALTER TABLE biuro_account
    ADD COLUMN mfa_enabled BOOLEAN NOT NULL DEFAULT FALSE,
    ADD COLUMN mfa_secret_enc TEXT NULL,
    ADD COLUMN mfa_pending_secret_enc TEXT NULL,
    ADD COLUMN mfa_last_totp_step BIGINT NOT NULL DEFAULT -1,
    ADD COLUMN mfa_puk_hash CHAR(64) CHARACTER SET ascii COLLATE ascii_bin NULL;

CREATE TABLE biuro_mfa_challenge (
    challenge_hash CHAR(64) CHARACTER SET ascii COLLATE ascii_bin PRIMARY KEY,
    account_id VARCHAR(36) NOT NULL,
    expires_at TIMESTAMP(6) NOT NULL,
    failed_attempts INTEGER NOT NULL DEFAULT 0,
    created_at TIMESTAMP(6) NOT NULL,
    FOREIGN KEY (account_id) REFERENCES biuro_account(id) ON DELETE CASCADE,
    INDEX idx_biuro_mfa_challenge_expiry (expires_at)
) ENGINE=InnoDB;

CREATE TABLE biuro_trusted_device (
    id VARCHAR(36) PRIMARY KEY,
    account_id VARCHAR(36) NOT NULL,
    token_hash CHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL UNIQUE,
    created_at TIMESTAMP(6) NOT NULL,
    expires_at TIMESTAMP(6) NOT NULL,
    last_used_at TIMESTAMP(6) NOT NULL,
    FOREIGN KEY (account_id) REFERENCES biuro_account(id) ON DELETE CASCADE,
    INDEX idx_biuro_trusted_device_account (account_id),
    INDEX idx_biuro_trusted_device_expiry (expires_at)
) ENGINE=InnoDB;
