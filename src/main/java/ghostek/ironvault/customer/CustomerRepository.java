package ghostek.ironvault.customer;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
public interface CustomerRepository extends JpaRepository<Customer, Long> {
    // Exists: returns T/F instead of loading the whole customer
    // By: "where ..."
    // DocumentType  And  DocumentCountry  And  DocumentNumber:
    // each part must match a field name in Customer, exactly
    boolean existsByDocumentTypeAndDocumentCountryAndDocumentNumber(
            DocumentType documentType, String documentCountry, String documentNumber);

    boolean existsByEmail(String email);

    Optional<Customer> findByEmail(String email); // for login, when we build auth

    // SELECT ... FOR UPDATE: PostgreSQL locks the row until the transaction ends, so a second PATCH of the
    // same customer waits instead of reading data the first one is about to change
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select c from Customer c where c.id = :id")
    Optional<Customer> findByIdForUpdate(Long id);
}
