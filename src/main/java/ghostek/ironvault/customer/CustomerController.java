package ghostek.ironvault.customer;

import ghostek.ironvault.customer.dto.CustomerRequest;
import ghostek.ironvault.customer.dto.CustomerResponse;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

// This class will handle incoming HTTP requests (like GET, POST,...)

// @RestController = @Controller + @ResponseBody
// @Controller: Marks the class as a web request handler component in the Spring context
// @ResponseBody: Tells Spring that the data returned by every method in the class should be
// written into the HTTP response body
@RestController
// RequestMapping supports all HTTP methods, whereas GetMapping only GET
@RequestMapping("/api/customers")
public class CustomerController {
    private final CustomerService customerService;

    public CustomerController(CustomerService customerService){
        this.customerService = customerService;
    }

    // PostMapping maps POST request to /api/customers
    // Content-Type: application/json
    // @Valid runs the Bean Validation rules of CustomerRequest first: a broken rule answers 400
    // before the service runs, so it never sees null or blank fields
    @PostMapping
    public CustomerResponse createCustomer(@Valid @RequestBody CustomerRequest request){ //@RequestBody is used
        return customerService.registerCustomer(request);
    }

    // GET /api/customers/{id}: 200 with the public fields, or 404 as ProblemDetail
    @GetMapping("/{id}")
    public CustomerResponse getCustomer(@PathVariable Long id) {
        return CustomerResponse.from(customerService.getById(id));
    }
}
