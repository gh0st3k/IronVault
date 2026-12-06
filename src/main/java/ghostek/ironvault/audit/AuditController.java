package ghostek.ironvault.audit;

import ghostek.ironvault.audit.dto.AuditEntryResponse;
import lombok.RequiredArgsConstructor;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.data.web.PagedModel;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/audit-log")
@RequiredArgsConstructor
public class AuditController {

    private final AuditService auditService;

    // GET /api/audit-log?page=0&size=20: Spring builds the Pageable from page and size (course page 13).
    // PagedModel is Spring Data's stable JSON for a page: the lines under "content", the totals under "page"
    @GetMapping
    public PagedModel<AuditEntryResponse> list(@ParameterObject @PageableDefault(size = 20) Pageable pageable) {
        return new PagedModel<>(auditService.list(pageable));
    }
}
