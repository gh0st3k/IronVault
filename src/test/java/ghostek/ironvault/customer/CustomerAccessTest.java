package ghostek.ironvault.customer;

import ghostek.ironvault.TestcontainersConfiguration;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import java.time.LocalDate;

import static ghostek.ironvault.common.security.TestTokens.asAdmin;
import static ghostek.ironvault.common.security.TestTokens.asCustomer;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// Who may reach which customer: a customer only their own record, an admin every record and the list
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class CustomerAccessTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private CustomerRepository customerRepository;

    private Long anaId;
    private Long beaId;

    @BeforeEach
    void saveAnaAndBea() {
        customerRepository.deleteAll();
        anaId = customerRepository.save(customer("11111111H", "ana@example.com")).getId();
        beaId = customerRepository.save(customer("22222222J", "bea@example.com")).getId();
    }

    @Test
    void list_asCustomer_returns403Problem() throws Exception {
        mockMvc.perform(get("/api/customers").with(asCustomer(anaId)))
                .andExpect(status().isForbidden())
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.detail").value("You may not access this resource"));
    }

    @Test
    void list_asAdmin_returnsEveryCustomer() throws Exception {
        mockMvc.perform(get("/api/customers").with(asAdmin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.page.totalElements").value(2));
    }

    private static Customer customer(String documentNumber, String email) {
        Customer customer = new Customer();
        customer.setDocumentType(DocumentType.DNI);
        customer.setDocumentCountry("ES");
        customer.setDocumentNumber(documentNumber);
        customer.setPasswordHash("not-used-here");
        customer.setFirstName("Test");
        customer.setFirstSurname("Customer");
        customer.setEmail(email);
        customer.setPhone("600000000");
        customer.setAddress("Rúa do Vilar 1");
        customer.setBirthDate(LocalDate.of(1990, 5, 17));
        return customer;
    }
}
