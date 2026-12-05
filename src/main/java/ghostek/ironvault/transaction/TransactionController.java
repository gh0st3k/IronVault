package ghostek.ironvault.transaction;

import ghostek.ironvault.transaction.dto.MovementRequest;
import ghostek.ironvault.transaction.dto.TransactionResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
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
