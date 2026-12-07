package ghostek.ironvault.audit;

import org.springframework.data.domain.Limit;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface AuditEntryRepository extends JpaRepository<AuditEntry, Long> {

    // Derived query (course page 11): Spring builds "where from_iban = ? or to_iban = ?" from the name, and the
    // Pageable adds the order, the offset and the count query. Called with the same IBAN twice: the lines an
    // account sent or received
    Page<AuditEntry> findByFromIbanOrToIban(String fromIban, String toIban, Pageable pageable);

    // The cursor feed: the newest lines, and then the ones older than the cursor. Limit caps a derived query; ids
    // grow with every line and never tie, so they work as the cursor
    List<AuditEntry> findAllByOrderByIdDesc(Limit limit);

    List<AuditEntry> findByIdLessThanOrderByIdDesc(Long id, Limit limit);
}
