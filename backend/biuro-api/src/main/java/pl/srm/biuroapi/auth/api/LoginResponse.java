package pl.srm.biuroapi.auth.api;

import pl.srm.biuroapi.auth.account.AccountPrincipal;
import pl.srm.biuroapi.auth.account.AccountRole;
import java.util.Set;

public record LoginResponse(String token, User user, String challengeToken, boolean enrollmentRequired,
                            String recoveryCode) {
    public LoginResponse(String token, User user) { this(token, user, null, false, null); }
    public static LoginResponse challenge(String challengeToken, boolean enrollmentRequired) {
        return new LoginResponse(null, null, challengeToken, enrollmentRequired, null);
    }
    public LoginResponse withRecoveryCode(String code) {
        return new LoginResponse(token, user, null, false, code);
    }
    public record User(String username, String displayName, boolean passwordChangeRequired,
                       Set<AccountRole> roles, boolean privacyAcknowledgementRequired) {
        public static User from(AccountPrincipal principal) {
            return new User(principal.username(), principal.displayName(), principal.passwordChangeRequired(),
                    principal.roles(), principal.privacyAcknowledgementRequired());
        }
    }
}
