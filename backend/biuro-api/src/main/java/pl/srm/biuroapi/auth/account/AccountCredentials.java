package pl.srm.biuroapi.auth.account;

// Deliberately no generated toString: credentials must not appear in logs.
public final class AccountCredentials {
    private final String id;
    private final String passwordHash;
    private final boolean active;
    private final boolean mfaEnabled;
    private final String mfaSecretEnc;
    private final String mfaPendingSecretEnc;
    private final long lastTotpStep;
    private final String mfaPukHash;

    public AccountCredentials(String id, String passwordHash, boolean active) {
        this(id, passwordHash, active, false, null, null, -1, null);
    }

    public AccountCredentials(String id, String passwordHash, boolean active, boolean mfaEnabled,
                              String mfaSecretEnc, String mfaPendingSecretEnc, long lastTotpStep,
                              String mfaPukHash) {
        this.id = id;
        this.passwordHash = passwordHash;
        this.active = active;
        this.mfaEnabled = mfaEnabled;
        this.mfaSecretEnc = mfaSecretEnc;
        this.mfaPendingSecretEnc = mfaPendingSecretEnc;
        this.lastTotpStep = lastTotpStep;
        this.mfaPukHash = mfaPukHash;
    }

    public String id() { return id; }
    public String passwordHash() { return passwordHash; }
    public boolean active() { return active; }
    public boolean mfaEnabled() { return mfaEnabled; }
    public String mfaSecretEnc() { return mfaSecretEnc; }
    public String mfaPendingSecretEnc() { return mfaPendingSecretEnc; }
    public long lastTotpStep() { return lastTotpStep; }
    public String mfaPukHash() { return mfaPukHash; }
}
