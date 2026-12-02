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
import org.springframework.test.web.servlet.ResultActions;

import java.time.LocalDate;
import java.util.Locale;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static ghostek.ironvault.common.security.TestTokens.asAdmin;
import static ghostek.ironvault.common.security.TestTokens.asCustomer;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// PATCH /api/customers/{id} through the whole application: HTTP, JSON Patch, validation and PostgreSQL
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class CustomerPatchTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private CustomerRepository customerRepository;

    private Long anaId;

    @BeforeEach
    void saveAnaAndBea() {
        customerRepository.deleteAll();
        anaId = customerRepository.save(customer("Ana", "11111111H")).getId();
        customerRepository.save(customer("Bea", "22222222J"));
    }

    // test first, then the changes: the email only changes if it is still the one the client read
    @Test
    void patch_contactFields_changesThemInTheDatabase() throws Exception {
        patchAna("""
                [
                  {"op": "test", "path": "/email", "value": "ana@example.com"},
                  {"op": "replace", "path": "/email", "value": "Ana.Lopez@Example.com"},
                  {"op": "replace", "path": "/address", "value": "Rúa Nova 2"}
                ]
                """)
                .andExpect(status().isNoContent());

        Customer saved = customerRepository.findById(anaId).orElseThrow();
        assertEquals("ana.lopez@example.com", saved.getEmail());
        assertEquals("Rúa Nova 2", saved.getAddress());
        assertEquals("600000000", saved.getPhone());
    }

    @Test
    void patch_firstName_returns422AndChangesNothing() throws Exception {
        patchAna("""
                [{"op": "replace", "path": "/firstName", "value": "Eva"}]
                """)
                .andExpect(status().isUnprocessableContent())
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.errors['/firstName']").value("Only /email, /phone and /address can be patched"));

        assertEquals("Ana", customerRepository.findById(anaId).orElseThrow().getFirstName());
    }

    @Test
    void patch_failedTest_returns409AndChangesNothing() throws Exception {
        patchAna("""
                [
                  {"op": "test", "path": "/phone", "value": "699999999"},
                  {"op": "replace", "path": "/phone", "value": "611111111"}
                ]
                """)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.title").value("Patch cannot be applied"));

        assertEquals("600000000", customerRepository.findById(anaId).orElseThrow().getPhone());
    }

    @Test
    void patch_emailOfAnotherCustomer_returns409() throws Exception {
        patchAna("""
                [{"op": "replace", "path": "/email", "value": "bea@example.com"}]
                """)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value("A customer with this email already exists"));
    }

    @Test
    void patch_unknownCustomer_returns404() throws Exception {
        mockMvc.perform(patch("/api/customers/{id}", anaId + 1000).with(asAdmin())
                        .contentType("application/json-patch+json")
                        .content("""
                                [{"op": "replace", "path": "/phone", "value": "611111111"}]
                                """))
                .andExpect(status().isNotFound());
    }

    private ResultActions patchAna(String body) throws Exception {
        return mockMvc.perform(patch("/api/customers/{id}", anaId).with(asCustomer(anaId))
                .contentType("application/json-patch+json")
                .content(body));
    }

    // Saved straight through the repository: these tests are about patching, not registering
    private static Customer customer(String firstName, String dni) {
        Customer customer = new Customer();
        customer.setDocumentType(DocumentType.DNI);
        customer.setDocumentCountry("ES");
        customer.setDocumentNumber(dni);
        customer.setPasswordHash("not-a-real-hash");
        customer.setFirstName(firstName);
        customer.setFirstSurname("García");
        customer.setEmail(firstName.toLowerCase(Locale.ROOT) + "@example.com");
        customer.setPhone("600000000");
        customer.setAddress("Rúa do Vilar 1");
        customer.setBirthDate(LocalDate.of(1990, 5, 17));
        return customer;
    }
}
