package ghostek.ironvault.transaction;

import ghostek.ironvault.transaction.dto.TransferRequest;
import ghostek.ironvault.transaction.dto.TransferResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

import java.net.URI;
import java.util.UUID;

@RestController
@RequestMapping("/api/transfers")
@RequiredArgsConstructor
public class TransferController {

    private final TransferService transferService;

    @GetMapping("/{id}")
    public TransferResponse getById(@PathVariable Long id) {
        return transferService.getById(id);
    }

    // @RequestHeader is required by default: no Idempotency-Key, or one that is not a UUID, is a 400 before the
    // service runs. The client makes one key per transfer it means and repeats it only when retrying
    @PostMapping
    public ResponseEntity<TransferResponse> transfer(@RequestHeader("Idempotency-Key") UUID idempotencyKey,
                                                     @Valid @RequestBody TransferRequest request) {
        TransferResponse transfer = transferService.transfer(idempotencyKey, request);
        // 201 Created + Location under the request URL: /api/transfers/{id}
        URI location = ServletUriComponentsBuilder
                .fromCurrentRequest()
                .path("/{id}")
                .buildAndExpand(transfer.id())
                .toUri();
        return ResponseEntity.created(location).body(transfer);
    }
}
