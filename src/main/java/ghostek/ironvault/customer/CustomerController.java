package ghostek.ironvault.customer;

import ghostek.ironvault.common.patch.JsonPatchOperation;
import ghostek.ironvault.customer.dto.CustomerRequest;
import ghostek.ironvault.customer.dto.CustomerDetailResponse;
import ghostek.ironvault.customer.dto.CustomerResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.data.web.PagedModel;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

import java.net.URI;
import java.util.List;

// This class will handle incoming HTTP requests (like GET, POST,...)

// @RestController = @Controller + @ResponseBody
// @Controller: Marks the class as a web request handler component in the Spring context
// @ResponseBody: Tells Spring that the data returned by every method in the class should be
// written into the HTTP response body
@RestController
// RequestMapping supports all HTTP methods, whereas GetMapping only GET
@RequestMapping("/api/customers")
// @Tag groups the endpoints of the class under one heading in Swagger UI and Scalar (course page 25)
@Tag(name = "Customers", description = "Register, read, change and close customers")
public class CustomerController {
    // The media type of a JSON Patch (RFC 6902). Spring has no constant for it
    private static final String JSON_PATCH = "application/json-patch+json";
    private static final String PROBLEM = "application/problem+json";

    private final CustomerService customerService;
    private final CustomerRegistration customerRegistration;

    public CustomerController(CustomerService customerService, CustomerRegistration customerRegistration){
        this.customerService = customerService;
        this.customerRegistration = customerRegistration;
    }

    // PostMapping maps POST request to /api/customers
    // Content-Type: application/json
    // @Valid runs the Bean Validation rules of CustomerRequest first: a broken rule answers 400
    // before the service runs, so it never sees null or blank fields
    // @SecurityRequirements with nothing inside: the API docs show registration without the token lock
    @Operation(summary = "Register a customer",
            description = "Creates a customer after checking the document, the password confirmation and that the customer is over 18, and gives them a EUR current account with the welcome credit (app.welcome-credit.amount). No access token needed.")
    @ApiResponses({
            @ApiResponse(responseCode = "201", description = "Customer created, Location points to it",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = CustomerResponse.class))),
            @ApiResponse(responseCode = "400", description = "Invalid data, or under 18",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "409", description = "Document or email already registered",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class)))
    })
    @PostMapping
    @SecurityRequirements
    public ResponseEntity<CustomerResponse> createCustomer(@Valid @RequestBody CustomerRequest request){ //@RequestBody is used
        CustomerResponse created = customerRegistration.register(request);

        // 201 Created + Location header with the URL of the new customer, e.g. /api/customers/7
        URI location = ServletUriComponentsBuilder
                .fromCurrentRequest()
                .path("/{id}")
                .buildAndExpand(created.id())
                .toUri();

        return ResponseEntity
                .created(location)
                .body(created);
    }

    // GET /api/customers?page=0&size=20: Spring builds the Pageable from the page and size parameters.
    // PagedModel writes the items under "content" and the totals under "page"; Spring Data warns that
    // writing a Page directly is not a stable JSON format
    @Operation(summary = "List customers",
            description = "One page of customers ordered by id, at most 100 per page; sort is ignored. Admin only.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "One page: content and page totals",
                    content = @Content(mediaType = "application/json")),
            @ApiResponse(responseCode = "401", description = "Missing, expired or invalid access token",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "403", description = "The caller is not an admin",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class)))
    })
    @GetMapping
    public PagedModel<CustomerResponse> listCustomers(@ParameterObject @PageableDefault(size = 20) Pageable pageable) {
        return new PagedModel<>(customerService.listCustomers(pageable));
    }

    // GET /api/customers/{id}: 200 with the whole record (never the hash), 403 for anyone but the customer or an
    // admin, or 404 as ProblemDetail
    @Operation(summary = "Get a customer by id",
            description = "The customer's record without the password. closedAt is null while the customer is active. The customer themselves or an admin.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Customer found",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = CustomerDetailResponse.class))),
            @ApiResponse(responseCode = "401", description = "Missing, expired or invalid access token",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "403", description = "Not the customer themselves or an admin (also for an id that does not exist)",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "404", description = "No customer with that id (admin only sees this)",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class)))
    })
    @GetMapping("/{id}")
    public CustomerDetailResponse getCustomer(
            @Parameter(description = "Id of the customer", example = "7") @PathVariable Long id) {
        return CustomerDetailResponse.from(customerService.getCustomer(id));
    }

    // PATCH /api/customers/{id} with a JSON Patch, e.g. [{"op": "replace", "path": "/phone", "value": "611111111"}].
    // consumes: any other Content-Type is 415. Changes email, phone or address only (see the service).
    // 204 with no body: the client knows what it changed, and GET /api/customers/{id} shows the result
    @Operation(summary = "Change the contact details",
            description = "JSON Patch (RFC 6902) on /email, /phone and /address only. The customer themselves or an admin.")
    @ApiResponses({
            @ApiResponse(responseCode = "204", description = "Patch applied, no body"),
            @ApiResponse(responseCode = "400", description = "Unreadable JSON, or an operation without op, path or value",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "401", description = "Missing, expired or invalid access token",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "403", description = "Not the customer themselves or an admin",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "404", description = "No customer with that id (admin only sees this)",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "409", description = "A test operation failed, the email belongs to another customer, or the customer is closed",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "415", description = "Content-Type is not application/json-patch+json",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "422", description = "The patch touches another path, gives a value of the wrong type, or leaves invalid data",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class)))
    })
    @PatchMapping(path = "/{id}", consumes = JSON_PATCH)
    public ResponseEntity<Void> patchCustomer(
            @Parameter(description = "Id of the customer", example = "7") @PathVariable Long id,
            @RequestBody List<JsonPatchOperation> operations) {
        customerService.patchContact(id, operations);
        return ResponseEntity.noContent().build();
    }

    // DELETE /api/customers/{id}: closes the customer and keeps the record. 204 also when it was already
    // closed (DELETE is idempotent); 404 for an unknown id
    @Operation(summary = "Close a customer",
            description = "Closes the customer and keeps the record, so the document and email stay taken. Closing twice is fine and keeps the first closing date. The customer themselves or an admin.")
    @ApiResponses({
            @ApiResponse(responseCode = "204", description = "Customer closed, also when it already was"),
            @ApiResponse(responseCode = "401", description = "Missing, expired or invalid access token",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "403", description = "Not the customer themselves or an admin",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "404", description = "No customer with that id (admin only sees this)",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "409", description = "The customer still has accounts that are not closed",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class)))
    })
    @DeleteMapping("/{id}")
    public ResponseEntity<Void> closeCustomer(
            @Parameter(description = "Id of the customer", example = "7") @PathVariable Long id) {
        customerService.closeCustomer(id);
        return ResponseEntity.noContent().build();
    }
}
