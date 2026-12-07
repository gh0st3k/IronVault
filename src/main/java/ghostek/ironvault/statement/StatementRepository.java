package ghostek.ironvault.statement;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;

@Repository
public interface StatementRepository extends JpaRepository<Statement, Long> {

    // Spring follows account and then its customer: is this statement of one of the customer's accounts?
    boolean existsByIdAndAccountCustomerId(Long id, Long customerId);

    // The newest statement of an account and month in one status. @EntityGraph loads its account in the same
    // query (course page 11): the response reads the IBAN, and the caller has no transaction open
    @EntityGraph(attributePaths = "account")
    Optional<Statement> findFirstByAccountIdAndMonthAndStatusOrderByIdDesc(Long accountId, LocalDate month,
                                                                           StatementStatus status);

    // The statements in one status created before a moment: "where status = ? and created_at < ?"
    List<Statement> findByStatusAndCreatedAtBefore(StatementStatus status, OffsetDateTime before);

    // A derived delete: Spring Data selects the statements in one status created before a moment, deletes them
    // and returns how many there were. It needs a transaction, which the service opens
    long deleteByStatusAndCreatedAtBefore(StatementStatus status, OffsetDateTime before);

    // One page of an account's statements, in the order the Pageable asks for. The account comes in the same
    // query, because the response reads its IBAN
    @EntityGraph(attributePaths = "account")
    Page<Statement> findByAccountId(Long accountId, Pageable pageable);
}
