package ghostek.ironvault.notification;

import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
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
@RequiredArgsConstructor
public class NotificationController {

    private final NotificationService notificationService;

    // GET /api/notifications/stream: Server-Sent Events (page 28). The web app opens it with fetch() and the
    // usual Authorization header, since EventSource cannot send one. Customers only: the admin has no
    // accounts, and its subject is not a customer id. @AuthenticationPrincipal hands over the decoded token,
    // whose expiry ends the stream
    @GetMapping(path = "/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    @PreAuthorize("hasRole('CUSTOMER')")
    public SseEmitter stream(Authentication authentication, @AuthenticationPrincipal Jwt jwt) {
        return notificationService.subscribe(Long.valueOf(authentication.getName()), jwt.getExpiresAt());
    }
}
