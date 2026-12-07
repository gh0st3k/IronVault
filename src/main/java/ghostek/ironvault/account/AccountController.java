package ghostek.ironvault.account;

import com.fasterxml.jackson.annotation.JsonView;
import ghostek.ironvault.account.dto.AccountRequest;
import ghostek.ironvault.account.dto.AccountResponse;
import ghostek.ironvault.account.dto.AccountStatusRequest;
import ghostek.ironvault.account.dto.AccountV2Response;
import ghostek.ironvault.account.dto.AccountViews;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

import java.net.URI;
import java.util.List;

// @RestController = @Controller + @ResponseBody: what each method returns is written as JSON
@RestController
// "/api" only: accounts are created under their customer but read by IBAN, two different paths
@RequestMapping("/api")
@RequiredArgsConstructor
public class AccountController {

    private final AccountService accountService;

    // POST /api/customers/{customerId}/accounts: the account belongs to that customer.
    // @Valid answers 400 before the service runs if type or currency is missing.
    // @JsonView on the method picks which fields of the body Jackson writes: here the full detail
    @PostMapping("/customers/{customerId}/accounts")
    @JsonView(AccountViews.Detail.class)
    public ResponseEntity<AccountResponse> open(@PathVariable Long customerId,
                                                @Valid @RequestBody AccountRequest request) {
        AccountResponse created = accountService.open(customerId, request);

        // 201 Created + Location. The new account lives at /api/accounts/{iban}, not under the request URL,
        // so we start from the context path instead of fromCurrentRequest()
        URI location = ServletUriComponentsBuilder
                .fromCurrentContextPath()
                .path("/api/accounts/{iban}")
                .buildAndExpand(created.iban())
                .toUri();

        return ResponseEntity
                .created(location)
                .body(created);
    }

    // GET /api/customers/{customerId}/accounts: 200 with the list, [] when the customer has none.
    // A list only needs the summary of each account
    @GetMapping("/customers/{customerId}/accounts")
    @JsonView(AccountViews.Summary.class)
    public List<AccountResponse> listByCustomer(@PathVariable Long customerId) {
        return accountService.listByCustomer(customerId);
    }

    // GET /api/accounts/{iban}: 200 with the account, or 404 as ProblemDetail.
    // version = "1.0": Spring calls this method only for version 1.0 of the API-Version header, which is also
    // the default when the header is missing (common.config.ApiVersionConfig, course page 21)
    @GetMapping(path = "/accounts/{iban}", version = "1.0")
    @JsonView(AccountViews.Detail.class)
    public AccountResponse getByIban(@PathVariable String iban) {
        return accountService.getByIban(iban);
    }

    // The same account in version 2.0, where balance and currency are one object. Same service call, so the
    // same access rule and the same 404
    @GetMapping(path = "/accounts/{iban}", version = "2.0")
    public AccountV2Response getByIbanV2(@PathVariable String iban) {
        return AccountV2Response.from(accountService.getByIban(iban));
    }

    // PUT /api/accounts/{iban}/status: an admin freezes or unfreezes the account. 200 with the detail view.
    // @Valid answers 400 if status is missing, and Jackson answers 400 for a value that is not an AccountStatus
    @PutMapping("/accounts/{iban}/status")
    @JsonView(AccountViews.Detail.class)
    public AccountResponse changeStatus(@PathVariable String iban, @Valid @RequestBody AccountStatusRequest request) {
        return accountService.changeStatus(iban, request.status());
    }

    // DELETE /api/accounts/{iban}: closes the account and keeps the record. 204 also when it was already
    // closed (DELETE is idempotent); 409 if it still has money; 404 for an unknown IBAN
    @DeleteMapping("/accounts/{iban}")
    public ResponseEntity<Void> close(@PathVariable String iban) {
        accountService.close(iban);
        return ResponseEntity.noContent().build();
    }
}
