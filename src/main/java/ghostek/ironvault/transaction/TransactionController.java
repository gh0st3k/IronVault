package ghostek.ironvault.transaction;

import ghostek.ironvault.transaction.dto.MovementRequest;
import ghostek.ironvault.transaction.dto.TransactionFeed;
import ghostek.ironvault.transaction.dto.TransactionResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.data.web.PagedModel;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

import java.net.URI;

// A deposit or a withdrawal is a new resource, a movement of the ledger: POST answers 201 with its Location
@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
public class TransactionController {

    private final TransactionService transactionService;

    @PostMapping("/accounts/{iban}/deposits")
    public ResponseEntity<TransactionResponse> deposit(@PathVariable String iban,
                                                       @Valid @RequestBody MovementRequest request) {
        return created(transactionService.deposit(iban, request));
    }

    @PostMapping("/accounts/{iban}/withdrawals")
    public ResponseEntity<TransactionResponse> withdraw(@PathVariable String iban,
                                                        @Valid @RequestBody MovementRequest request) {
        return created(transactionService.withdraw(iban, request));
    }

    // GET /api/accounts/{iban}/transactions?page=0&size=20&type=DEPOSIT&description=rent, newest first by
    // default; the size is capped at 100 in application.properties. PagedModel is Spring Data's stable JSON
    // for a page ("content" and "page"), instead of serialising PageImpl directly
    @GetMapping("/accounts/{iban}/transactions")
    public PagedModel<TransactionResponse> history(
            @PathVariable String iban,
            @RequestParam(required = false) TransactionType type,
            @RequestParam(required = false) String description,
            @PageableDefault(size = 20, sort = "id", direction = Sort.Direction.DESC) Pageable pageable) {
        return new PagedModel<>(transactionService.history(iban, type, description, pageable));
    }

    // GET /api/accounts/{iban}/transactions/feed?cursor=<id>&limit=20: the feed for infinite scrolling.
    // @Min/@Max on the parameters: Spring MVC validates them itself and answers 400 when they fail
    @GetMapping("/accounts/{iban}/transactions/feed")
    public TransactionFeed feed(@PathVariable String iban,
                                @RequestParam(required = false) Long cursor,
                                @RequestParam(defaultValue = "20") @Min(1) @Max(100) int limit) {
        return transactionService.feed(iban, cursor, limit);
    }

    @GetMapping("/transactions/{id}")
    public TransactionResponse getById(@PathVariable Long id) {
        return transactionService.getById(id);
    }

    // The movement lives at /api/transactions/{id}, not under the request URL: start from the context path
    private static ResponseEntity<TransactionResponse> created(TransactionResponse movement) {
        URI location = ServletUriComponentsBuilder
                .fromCurrentContextPath()
                .path("/api/transactions/{id}")
                .buildAndExpand(movement.id())
                .toUri();
        return ResponseEntity.created(location).body(movement);
    }
}
