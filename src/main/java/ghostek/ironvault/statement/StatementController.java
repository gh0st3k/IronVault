package ghostek.ironvault.statement;

import ghostek.ironvault.statement.dto.StatementResponse;
import ghostek.ironvault.statement.dto.StatementV2Response;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.headers.Header;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.data.web.PagedModel;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.YearMonth;

// @RestController = @Controller + @ResponseBody: what each method returns is written as JSON
@RestController
// "/api" only: statements are asked for under their account but read by id, two different paths
@RequestMapping("/api")
@RequiredArgsConstructor
// @Tag groups the endpoints of the class under one heading in the API docs (course page 25)
@Tag(name = "Statements", description = "Monthly statements, built in the background")
public class StatementController {

    private static final String PROBLEM = "application/problem+json";

    private final StatementService statementService;

    // POST /api/accounts/{iban}/statements?month=2026-12. Spring turns "2026-12" into a YearMonth: a missing or
    // malformed month answers 400 before this method runs.
    // 202 Accepted, not 201: the statement exists but is not built yet. Location says where to poll for it.
    // No version: the answer is always a PENDING statement, which has no figures, so it is the same in 1.0 and 2.0
    @Operation(summary = "Ask for a monthly statement",
            description = "Answers at once with the statement PENDING and builds it in the background; poll its Location until it is READY (or FAILED). The current month gives the month so far. The owner of the account or an admin.")
    @ApiResponses({
            @ApiResponse(responseCode = "202", description = "Statement accepted, PENDING. Location is where to poll",
                    headers = @Header(name = "Location", description = "URL of the statement, /api/statements/{id}"),
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = StatementResponse.class),
                            examples = @ExampleObject(name = "pending", summary = "Accepted: no figures until it is READY", value = """
                                    {"id": 1, "iban": "ES8099990001450000000001", "month": "2026-11", "status": "PENDING",
                                     "createdAt": "2026-12-08T16:01:21Z"}"""))),
            @ApiResponse(responseCode = "400", description = "Missing or malformed month, or a month that has not started",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class),
                            examples = @ExampleObject(name = "futureMonth", summary = "A month that has not started", value = """
                                    {"title": "Invalid input", "status": 400, "detail": "Month 2099-01 has not started yet",
                                     "instance": "/api/accounts/ES8099990001450000000001/statements"}"""))),
            @ApiResponse(responseCode = "401", description = "Missing, expired or invalid access token",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "403", description = "The caller does not own the account (also for an IBAN that does not exist)",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "404", description = "No account with that IBAN (admin only sees this)",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class)))
    })
    @PostMapping("/accounts/{iban}/statements")
    public ResponseEntity<StatementResponse> request(
            @Parameter(description = "IBAN of the account", example = "ES8099990001450000000001") @PathVariable String iban,
            @Parameter(description = "Month of the statement, yyyy-MM", example = "2026-11") @RequestParam YearMonth month) {
        StatementResponse pending = statementService.request(iban, month);

        URI location = ServletUriComponentsBuilder
                .fromCurrentContextPath()
                .path("/api/statements/{id}")
                .buildAndExpand(pending.id())
                .toUri();

        return ResponseEntity
                .accepted()
                .location(location)
                .body(pending);
    }

    // GET /api/accounts/{iban}/statements?page=0&size=20: the collection the statements are posted to also
    // answers GET (Tema 3), so a client that lost the Location can find them again. PagedModel puts the
    // statements under "content" and the totals under "page" (course page 13)
    @Operation(summary = "List the statements of an account, version 1.0",
            description = "Newest first, 20 per page by default, every status; the figures only once READY. An empty page when there is none. The owner or an admin. Two versions, chosen with the API-Version header: 1.0 (the default, deprecated) with the figures as bare numbers, 2.0 with each figure as {amount, currency}.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "One page of statements",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = PagedModel.class))),
            @ApiResponse(responseCode = "401", description = "Missing, expired or invalid access token",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "403", description = "The account is not the caller's",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "404", description = "No account with that IBAN (admin)",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class)))
    })
    @GetMapping(path = "/accounts/{iban}/statements", version = "1.0")
    public PagedModel<StatementResponse> list(@Parameter(description = "IBAN of the account", example = "ES8099990001450000000001")
                                              @PathVariable String iban,
                                              @ParameterObject @PageableDefault(size = 20) Pageable pageable) {
        return new PagedModel<>(statementService.list(iban, pageable));
    }

    // The same page in version 2.0 (course page 21), where each figure carries the currency of the account
    @Operation(summary = "List the statements of an account, version 2.0",
            description = "Sent with API-Version: 2.0. The same page, with each figure as {amount, currency}.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "One page of statements",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = PagedModel.class))),
            @ApiResponse(responseCode = "401", description = "Missing, expired or invalid access token",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "403", description = "The account is not the caller's",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "404", description = "No account with that IBAN (admin)",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class)))
    })
    @GetMapping(path = "/accounts/{iban}/statements", version = "2.0")
    public PagedModel<StatementV2Response> listV2(@Parameter(description = "IBAN of the account", example = "ES8099990001450000000001")
                                                  @PathVariable String iban,
                                                  @ParameterObject @PageableDefault(size = 20) Pageable pageable) {
        return new PagedModel<>(statementService.listV2(iban, pageable));
    }

    // GET /api/statements/{id}: 200 with its status and, once READY, its figures
    @Operation(summary = "Get a statement by id, version 1.0",
            description = "PENDING while it is built, then READY with its figures, or FAILED. The owner of its account or an admin. Two versions, chosen with the API-Version header: 1.0 (the default, deprecated) with the figures as bare numbers, 2.0 with each figure as {amount, currency}.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Statement found",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = StatementResponse.class))),
            @ApiResponse(responseCode = "401", description = "Missing, expired or invalid access token",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "403", description = "The caller does not own the statement (also for an id that does not exist)",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "404", description = "No statement with that id (admin only sees this)",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class)))
    })
    @GetMapping(path = "/statements/{id}", version = "1.0")
    public StatementResponse getById(
            @Parameter(description = "Id of the statement", example = "1") @PathVariable Long id) {
        return statementService.getById(id);
    }

    // The same statement in version 2.0. Same access rule as 1.0, written once in the service
    @Operation(summary = "Get a statement by id, version 2.0",
            description = "Sent with API-Version: 2.0. The same statement, with each figure as {amount, currency} in the currency of its account; left out until it is READY.")
    @ApiResponses({
            // springdoc keeps one GET per path, and the 2.0 schema is the one it shows, so the polling examples
            // go here, with 2.0 bodies
            @ApiResponse(responseCode = "200", description = "Statement found",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = StatementV2Response.class),
                            examples = {
                                    @ExampleObject(name = "pending", summary = "Still being built: poll again", value = """
                                            {"id": 1, "iban": "ES8099990001450000000001", "month": "2026-11", "status": "PENDING",
                                             "createdAt": "2026-12-08T16:01:21Z"}"""),
                                    @ExampleObject(name = "ready", summary = "Built, with its figures", value = """
                                            {"id": 1, "iban": "ES8099990001450000000001", "month": "2026-11", "status": "READY",
                                             "openingBalance": {"amount": 0.00, "currency": "EUR"},
                                             "closingBalance": {"amount": 79.50, "currency": "EUR"},
                                             "totalIn": {"amount": 100.00, "currency": "EUR"},
                                             "totalOut": {"amount": 20.50, "currency": "EUR"},
                                             "movementCount": 2, "createdAt": "2026-12-08T16:01:43Z", "readyAt": "2026-12-08T16:01:44Z"}""")})),
            @ApiResponse(responseCode = "401", description = "Missing, expired or invalid access token",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "403", description = "The caller does not own the statement (also for an id that does not exist)",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "404", description = "No statement with that id (admin only sees this)",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class)))
    })
    @GetMapping(path = "/statements/{id}", version = "2.0")
    public StatementV2Response getByIdV2(
            @Parameter(description = "Id of the statement", example = "1") @PathVariable Long id) {
        return statementService.getByIdV2(id);
    }

    // The same statement as a CSV file when the client sends Accept: text/csv (content negotiation): the same URL,
    // another representation. produces makes Spring choose this mapping for that Accept and the JSON ones for the
    // rest; a type no mapping produces, such as application/xml, is 406. No version: a file has no 1.0 and 2.0.
    // Content-Disposition: attachment tells a browser to save it under that name instead of showing it
    @Operation(summary = "Download a statement as CSV",
            description = "Sent with Accept: text/csv. The movements of the statement's month, oldest first: date (ISO 8601, UTC), type, description, amount and balance after it, with two decimals and a point. Text fields follow RFC 4180. Only a READY statement. The owner of its account or an admin.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "The file, with a header line and one line per movement",
                    headers = @Header(name = "Content-Disposition", description = "attachment; filename=\"statement-<IBAN>-<yyyy-MM>.csv\""),
                    content = @Content(mediaType = "text/csv", schema = @Schema(type = "string",
                            example = "date,type,description,amount,balance_after\r\n2026-12-01T09:30:00Z,DEPOSIT,Salary,100.00,100.00\r\n"))),
            @ApiResponse(responseCode = "401", description = "Missing, expired or invalid access token",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "403", description = "The caller does not own the statement (also for an id that does not exist)",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "404", description = "No statement with that id (admin only sees this)",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "406", description = "The Accept header asks for a type the API does not produce",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "409", description = "The statement is PENDING or FAILED: it has no movements to give",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class)))
    })
    @GetMapping(path = "/statements/{id}", produces = "text/csv")
    public ResponseEntity<String> getCsv(
            @Parameter(description = "Id of the statement", example = "1") @PathVariable Long id) {
        StatementCsv csv = statementService.getCsv(id);
        // The charset is written by hand: a String is otherwise sent as ISO-8859-1, and descriptions may have accents
        return ResponseEntity.ok()
                .contentType(new MediaType("text", "csv", StandardCharsets.UTF_8))
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment()
                        .filename(csv.filename()).build().toString())
                .body(csv.content());
    }

    // DELETE /api/statements/{id}: 204 with no body. The row is removed, so the statement is not there any more
    @Operation(summary = "Delete a statement",
            description = "Removes a READY or FAILED statement; the bank can build it again at any time. Afterwards the id is unknown, so a second DELETE is 404 for an admin. The owner of its account or an admin.")
    @ApiResponses({
            @ApiResponse(responseCode = "204", description = "Deleted, no body"),
            @ApiResponse(responseCode = "401", description = "Missing, expired or invalid access token",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "403", description = "The caller does not own the statement (also for an id that does not exist)",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "404", description = "No statement with that id (admin only sees this)",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "409", description = "The statement is still PENDING",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class),
                            examples = @ExampleObject(name = "stillPending", summary = "Its job is still running", value = """
                                    {"title": "Business rule violated", "status": 409,
                                     "detail": "Statement 2 is still being built and cannot be deleted",
                                     "instance": "/api/statements/2"}""")))
    })
    @DeleteMapping("/statements/{id}")
    public ResponseEntity<Void> delete(
            @Parameter(description = "Id of the statement", example = "1") @PathVariable Long id) {
        statementService.delete(id);
        return ResponseEntity.noContent().build();
    }
}
