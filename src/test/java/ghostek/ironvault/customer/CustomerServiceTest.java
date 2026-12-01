package ghostek.ironvault.customer;

import ghostek.ironvault.customer.dto.CustomerRequest;
import ghostek.ironvault.customer.dto.CustomerResponse;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

// Mockito stands in for the repository and the encoder, so only the service's own logic runs: no Spring, no database
@ExtendWith(MockitoExtension.class)
class CustomerServiceTest {

    @Mock
    private CustomerRepository customerRepository;

    @Mock
    private PasswordEncoder passwordEncoder;

    // Builds the real service through its constructor, passing the two mocks
    @InjectMocks
    private CustomerService customerService;

    @Test
    void registerCustomer_validRequest_savesNormalizedDataAndTheHash() {
        when(passwordEncoder.encode("Secret123!")).thenReturn("argon2-hash");
        // save gives back what it receives, like the real one apart from the id
        when(customerRepository.save(any(Customer.class))).thenAnswer(call -> call.getArgument(0));

        CustomerResponse response = customerService.registerCustomer(validRequest());

        // The captor catches the Customer the service built, so we can look inside it
        ArgumentCaptor<Customer> saved = ArgumentCaptor.forClass(Customer.class);
        verify(customerRepository).save(saved.capture());
        Customer customer = saved.getValue();
        assertEquals("12345678Z", customer.getDocumentNumber());
        assertEquals("ES", customer.getDocumentCountry());
        assertEquals("ana@example.com", customer.getEmail());
        assertEquals("argon2-hash", customer.getPasswordHash());
        assertEquals("Ana", customer.getFirstName());
        assertNull(customer.getSecondSurname());
        assertEquals("Ana", response.firstName());
    }

    private static CustomerRequest validRequest() {
        return request("Secret123!", LocalDate.of(1990, 5, 17));
    }

    // A valid adult registration, typed the careless way a client might: spaces, lowercase, a blank second surname
    private static CustomerRequest request(String confirmPassword, LocalDate birthDate) {
        return new CustomerRequest(DocumentType.DNI, " es ", "12345678-z", "Secret123!", confirmPassword,
                " Ana ", " García ", "  ", " Ana@Example.COM ", " 600123123 ", " Rúa do Vilar 1 ", birthDate);
    }
}
