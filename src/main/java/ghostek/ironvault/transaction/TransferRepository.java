package ghostek.ironvault.transaction;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Optional;
import java.util.UUID;

@Repository
public interface TransferRepository extends JpaRepository<Transfer, Long> {

    // Derived query: the transfer a previous request with this Idempotency-Key created from this account, if any.
    // A key belongs to its source account (#375), so FromAccountIban walks transfer.fromAccount.iban
    Optional<Transfer> findByFromAccountIbanAndIdempotencyKey(String fromIban, UUID idempotencyKey);

    // A transfer belongs to the customers on both sides. JPQL because a derived name cannot say "a or b"
    // around the same id without repeating it; one query, no entity loaded
    @Query("""
            select count(t) > 0 from Transfer t
            where t.id = :id and (t.fromAccount.customer.id = :customerId or t.toAccount.customer.id = :customerId)
            """)
    boolean isParty(@Param("id") Long id, @Param("customerId") Long customerId);
}
