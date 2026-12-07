package ghostek.ironvault.statement;

import ghostek.ironvault.statement.dto.StatementResponse;
import lombok.RequiredArgsConstructor;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.data.web.PagedModel;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

import java.net.URI;
import java.time.YearMonth;

// @RestController = @Controller + @ResponseBody: what each method returns is written as JSON
@RestController
// "/api" only: statements are asked for under their account but read by id, two different paths
@RequestMapping("/api")
@RequiredArgsConstructor
public class StatementController {

    private final StatementService statementService;

    // POST /api/accounts/{iban}/statements?month=2026-12. Spring turns "2026-12" into a YearMonth: a missing or
    // malformed month answers 400 before this method runs.
    // 202 Accepted, not 201: the statement exists but is not built yet. Location says where to poll for it
    @PostMapping("/accounts/{iban}/statements")
    public ResponseEntity<StatementResponse> request(@PathVariable String iban, @RequestParam YearMonth month) {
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
    @GetMapping("/accounts/{iban}/statements")
    public PagedModel<StatementResponse> list(@PathVariable String iban,
                                              @ParameterObject @PageableDefault(size = 20) Pageable pageable) {
        return new PagedModel<>(statementService.list(iban, pageable));
    }

    // GET /api/statements/{id}: 200 with its status and, once READY, its figures
    @GetMapping("/statements/{id}")
    public StatementResponse getById(@PathVariable Long id) {
        return statementService.getById(id);
    }
}
