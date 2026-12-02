package ghostek.ironvault.customer;

import ghostek.ironvault.common.patch.JsonPatchOperation;
import ghostek.ironvault.customer.dto.CustomerRequest;
import ghostek.ironvault.customer.dto.CustomerResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import jakarta.validation.Valid;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.data.web.PagedModel;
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
public class CustomerController {
    // The media type of a JSON Patch (RFC 6902). Spring has no constant for it
    private static final String JSON_PATCH = "application/json-patch+json";

    private final CustomerService customerService;

    public CustomerController(CustomerService customerService){
        this.customerService = customerService;
    }

    // PostMapping maps POST request to /api/customers
    // Content-Type: application/json
    // @Valid runs the Bean Validation rules of CustomerRequest first: a broken rule answers 400
    // before the service runs, so it never sees null or blank fields
    // @SecurityRequirements with nothing inside: the API docs show registration without the token lock
    @PostMapping
    @SecurityRequirements
    public ResponseEntity<CustomerResponse> createCustomer(@Valid @RequestBody CustomerRequest request){ //@RequestBody is used
        CustomerResponse created = customerService.registerCustomer(request);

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
    @GetMapping
    public PagedModel<CustomerResponse> listCustomers(@PageableDefault(size = 20) Pageable pageable) {
        return new PagedModel<>(customerService.listCustomers(pageable));
    }

    // GET /api/customers/{id}: 200 with the public fields, 403 for anyone but the customer or an admin, or 404 as
    // ProblemDetail
    @GetMapping("/{id}")
    public CustomerResponse getCustomer(@PathVariable Long id) {
        return CustomerResponse.from(customerService.getCustomer(id));
    }

    // PATCH /api/customers/{id} with a JSON Patch, e.g. [{"op": "replace", "path": "/phone", "value": "611111111"}].
    // consumes: any other Content-Type is 415. Changes email, phone or address only (see the service).
    // 204 with no body: the client knows what it changed, and GET /api/customers/{id} shows the result
    @PatchMapping(path = "/{id}", consumes = JSON_PATCH)
    public ResponseEntity<Void> patchCustomer(@PathVariable Long id, @RequestBody List<JsonPatchOperation> operations) {
        customerService.patchContact(id, operations);
        return ResponseEntity.noContent().build();
    }

    // DELETE /api/customers/{id}: closes the customer and keeps the record. 204 also when it was already
    // closed (DELETE is idempotent); 404 for an unknown id
    @DeleteMapping("/{id}")
    public ResponseEntity<Void> closeCustomer(@PathVariable Long id) {
        customerService.closeCustomer(id);
        return ResponseEntity.noContent().build();
    }
}
