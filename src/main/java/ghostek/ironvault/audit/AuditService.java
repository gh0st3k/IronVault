package ghostek.ironvault.audit;

import ghostek.ironvault.account.Iban;
import ghostek.ironvault.audit.dto.AuditEntryResponse;
import ghostek.ironvault.audit.dto.AuditFeed;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Limit;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.util.List;

@Service
@RequiredArgsConstructor
public class AuditService {

    private final AuditEntryRepository auditEntryRepository;

    // Only an admin reads the audit log. Newest first: ids grow with every line, so the highest id is the
    // latest one. The client's sort is ignored, as in the customer list.
    // With an IBAN only the lines where that account sent or received the money. The IBAN is normalized first, as
    // everywhere else, so one typed with spaces or in lower case finds its lines; the account is not looked up:
    // the log outlives the accounts it names, and no line is an empty page.
    // No IBAN, or a blank one, is every line, as before
    @PreAuthorize("hasRole('ADMIN')")
    @Transactional(readOnly = true)
    public Page<AuditEntryResponse> list(String iban, Pageable pageable) {
        Pageable newestFirst = PageRequest.of(pageable.getPageNumber(), pageable.getPageSize(),
                Sort.by(Sort.Direction.DESC, "id"));
        String normalized = Iban.normalize(iban);
        Page<AuditEntry> lines = StringUtils.hasText(normalized)
                ? auditEntryRepository.findByFromIbanOrToIban(normalized, normalized, newestFirst)
                : auditEntryRepository.findAll(newestFirst);
        return lines.map(AuditEntryResponse::from);
    }

    // Cursor feed (course page 13), as the history of an account has: newest first, then older than the cursor. A
    // page number moves when new lines arrive at the top; "older than this id" does not. One extra line is read to
    // know whether there is a next page, so no count query runs and nextCursor is null exactly on the last one
    @PreAuthorize("hasRole('ADMIN')")
    @Transactional(readOnly = true)
    public AuditFeed feed(Long cursor, int limit) {
        List<AuditEntry> rows = cursor == null
                ? auditEntryRepository.findAllByOrderByIdDesc(Limit.of(limit + 1))
                : auditEntryRepository.findByIdLessThanOrderByIdDesc(cursor, Limit.of(limit + 1));

        boolean more = rows.size() > limit;
        List<AuditEntry> page = more ? rows.subList(0, limit) : rows;
        Long nextCursor = more ? page.getLast().getId() : null;
        return new AuditFeed(page.stream().map(AuditEntryResponse::from).toList(), nextCursor);
    }
}
