package ghostek.ironvault.audit;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface AuditEntryRepository extends JpaRepository<AuditEntry, Long> {

    // Derived query (course page 11): Spring builds "where from_iban = ? or to_iban = ?" from the name, and the
    // Pageable adds the order, the offset and the count query. Called with the same IBAN twice: the lines an
    // account sent or received
    Page<AuditEntry> findByFromIbanOrToIban(String fromIban, String toIban, Pageable pageable);
}
