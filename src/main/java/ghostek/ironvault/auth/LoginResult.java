package ghostek.ironvault.auth;

import ghostek.ironvault.auth.dto.TokenResponse;

// What a login or a refresh gives the controller: the access token for the JSON body, and the refresh token
// for the cookie, which never appears in the body
public record LoginResult(TokenResponse tokens, String refreshToken) {
}
