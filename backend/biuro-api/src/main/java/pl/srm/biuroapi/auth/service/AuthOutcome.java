package pl.srm.biuroapi.auth.service;

import pl.srm.biuroapi.auth.api.LoginResponse;

public record AuthOutcome(LoginResponse response, String trustedDeviceToken, boolean clearTrustedDevice) {
    public static AuthOutcome response(LoginResponse response) { return new AuthOutcome(response, null, false); }
}
