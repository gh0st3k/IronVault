package ghostek.ironvault.audit;

import ghostek.ironvault.audit.dto.AuditEntryResponse;
import ghostek.ironvault.audit.dto.AuditFeed;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import lombok.RequiredArgsConstructor;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.data.web.PagedModel;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/audit-log")
@RequiredArgsConstructor
// @Tag groups the endpoints of the class under one heading in the API docs (course page 25)
@Tag(name = "Audit log", description = "One line per completed transfer, for administrators")
public class AuditController {

    private static final String PROBLEM = "application/problem+json";

    private final AuditService auditService;

    // GET /api/audit-log?page=0&size=20: Spring builds the Pageable from page and size (course page 13).
    // PagedModel is Spring Data's stable JSON for a page: the lines under "content", the totals under "page"
    @Operation(summary = "Page through the audit log",
            description = "One line per completed transfer, written right after it committed. With iban, only the lines where that account sent or received the money; an IBAN no line has gives an empty page. Newest first, 20 per page by default. Admin only.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "One page of the log",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = PagedModel.class))),
            @ApiResponse(responseCode = "401", description = "Missing, expired or invalid access token",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "403", description = "The caller is not an admin",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class)))
    })
    @GetMapping
    public PagedModel<AuditEntryResponse> list(
            @Parameter(description = "Only the lines this account sent or received", example = "ES8099990001450000000001")
            @RequestParam(required = false) String iban,
            @ParameterObject @PageableDefault(size = 20) Pageable pageable) {
        return new PagedModel<>(auditService.list(iban, pageable));
    }

    // GET /api/audit-log/feed?cursor=<id>&limit=20: the log read with a cursor. @Min/@Max on the parameter: Spring
    // MVC validates it itself and answers 400 when it fails, as in the feed of movements
    @Operation(summary = "Read the audit log with a cursor",
            description = "Newest first. Send the nextCursor of the last answer as cursor to get the older lines; nextCursor is null on the last page. New lines never shift a page. Admin only.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Lines and the cursor of the next page",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = AuditFeed.class))),
            @ApiResponse(responseCode = "400", description = "limit is not between 1 and 100",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "401", description = "Missing, expired or invalid access token",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "403", description = "The caller is not an admin",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class)))
    })
    @GetMapping("/feed")
    public AuditFeed feed(
            @Parameter(description = "Id of the last line already received; omit it for the newest", example = "120")
            @RequestParam(required = false) Long cursor,
            @Parameter(description = "Lines to return, from 1 to 100", example = "20")
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int limit) {
        return auditService.feed(cursor, limit);
    }
}
