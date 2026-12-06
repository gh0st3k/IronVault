package ghostek.ironvault.standingorder;

import ghostek.ironvault.standingorder.dto.StandingOrderRequest;
import ghostek.ironvault.standingorder.dto.StandingOrderResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

import java.net.URI;
import java.util.List;

// @RestController = @Controller + @ResponseBody: what each method returns is written as JSON
@RestController
// "/api" only: orders are created under their account but reached by their own id, two different paths
@RequestMapping("/api")
@RequiredArgsConstructor
public class StandingOrderController {

    private final StandingOrderService standingOrderService;

    // POST /api/accounts/{iban}/standing-orders: @Valid answers 400 with the field errors before the service
    @PostMapping("/accounts/{iban}/standing-orders")
    public ResponseEntity<StandingOrderResponse> create(@PathVariable String iban,
                                                        @Valid @RequestBody StandingOrderRequest request) {
        StandingOrderResponse created = standingOrderService.create(iban, request);

        // 201 Created + Location. The order lives at /api/standing-orders/{id}, not under the request URL
        URI location = ServletUriComponentsBuilder
                .fromCurrentContextPath()
                .path("/api/standing-orders/{id}")
                .buildAndExpand(created.id())
                .toUri();
        return ResponseEntity.created(location).body(created);
    }

    // GET /api/accounts/{iban}/standing-orders: 200 with the active orders, [] when there are none
    @GetMapping("/accounts/{iban}/standing-orders")
    public List<StandingOrderResponse> listByAccount(@PathVariable String iban) {
        return standingOrderService.listByAccount(iban);
    }

    // DELETE /api/standing-orders/{id}: 204, also when it was already cancelled (DELETE is idempotent)
    @DeleteMapping("/standing-orders/{id}")
    public ResponseEntity<Void> cancel(@PathVariable Long id) {
        standingOrderService.cancel(id);
        return ResponseEntity.noContent().build();
    }
}
