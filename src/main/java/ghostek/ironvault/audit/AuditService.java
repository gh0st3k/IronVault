package ghostek.ironvault.audit;

import ghostek.ironvault.audit.dto.AuditEntryResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

@Service
@RequiredArgsConstructor
public class AuditService {

    private final AuditEntryRepository auditEntryRepository;

    // Only an admin reads the audit log. Newest first: ids grow with every line, so the highest id is the
    // latest one. The client's sort is ignored, as in the customer list.
    // With an IBAN only the lines where that account sent or received the money. The IBAN is compared as written
    // and the account is not looked up: the log outlives the accounts it names, and no line is an empty page.
    // No IBAN, or a blank one, is every line, as before
    @PreAuthorize("hasRole('ADMIN')")
    @Transactional(readOnly = true)
    public Page<AuditEntryResponse> list(String iban, Pageable pageable) {
        Pageable newestFirst = PageRequest.of(pageable.getPageNumber(), pageable.getPageSize(),
                Sort.by(Sort.Direction.DESC, "id"));
        Page<AuditEntry> lines = StringUtils.hasText(iban)
                ? auditEntryRepository.findByFromIbanOrToIban(iban, iban, newestFirst)
                : auditEntryRepository.findAll(newestFirst);
        return lines.map(AuditEntryResponse::from);
    }
}
