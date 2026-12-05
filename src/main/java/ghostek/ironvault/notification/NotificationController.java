package ghostek.ironvault.notification;

import ghostek.ironvault.notification.dto.TransferNotification;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

@RestController
@RequestMapping("/api/notifications")
// @Tag groups the endpoints of the class under one heading in the API docs (course page 25)
@Tag(name = "Notifications", description = "Live events for the logged-in customer")
@RequiredArgsConstructor
public class NotificationController {

    private final NotificationService notificationService;

    // GET /api/notifications/stream: Server-Sent Events (page 28). The web app opens it with fetch() and the
    // usual Authorization header, since EventSource cannot send one. Customers only: the admin has no
    // accounts, and its subject is not a customer id. @AuthenticationPrincipal hands over the decoded token,
    // whose expiry ends the stream
    @Operation(summary = "Open the notification stream",
            description = "Server-Sent Events: a connected event first, then transfer-sent and transfer-received "
                    + "with the transfer as data, and a heartbeat comment from time to time. The stream ends when "
                    + "the access token expires. Customers only: the admin has no accounts.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Stream open",
                    content = @Content(mediaType = MediaType.TEXT_EVENT_STREAM_VALUE,
                            schema = @Schema(implementation = TransferNotification.class))),
            @ApiResponse(responseCode = "401", description = "Missing, expired or invalid access token",
                    content = @Content(mediaType = "application/problem+json",
                            schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "403", description = "The caller is not a customer",
                    content = @Content(mediaType = "application/problem+json",
                            schema = @Schema(implementation = ProblemDetail.class)))
    })
    @GetMapping(path = "/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    @PreAuthorize("hasRole('CUSTOMER')")
    public SseEmitter stream(Authentication authentication, @AuthenticationPrincipal Jwt jwt) {
        return notificationService.subscribe(Long.valueOf(authentication.getName()), jwt.getExpiresAt());
    }
}
