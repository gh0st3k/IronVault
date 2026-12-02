package ghostek.ironvault.auth.dto;

// accessToken goes in the Authorization header of the next requests: "Bearer <accessToken>".
// expiresIn: seconds until it stops working
public record TokenResponse(String accessToken, String tokenType, long expiresIn) {
}
