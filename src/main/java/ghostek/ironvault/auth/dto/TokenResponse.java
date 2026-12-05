package ghostek.ironvault.auth.dto;

import io.swagger.v3.oas.annotations.media.Schema;

// accessToken goes in the Authorization header of the next requests: "Bearer <accessToken>".
// expiresIn: seconds until it stops working
@Schema(description = "Access token and how to send it")
public record TokenResponse(
        @Schema(description = "Signed JWT for the Authorization header", example = "eyJhbGciOiJIUzI1NiJ9...")
        String accessToken,
        @Schema(description = "Scheme to put before the token", example = "Bearer")
        String tokenType,
        @Schema(description = "Seconds until the access token stops working", example = "900")
        long expiresIn) {
}
