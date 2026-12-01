package ghostek.ironvault.customer;

import org.springframework.data.jpa.repository.JpaRepository;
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
}
