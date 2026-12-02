package ghostek.ironvault.customer;

import ghostek.ironvault.TestcontainersConfiguration;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.MockMvc;

import java.time.LocalDate;
import java.time.OffsetDateTime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static ghostek.ironvault.common.security.TestTokens.asAdmin;
import static ghostek.ironvault.common.security.TestTokens.asCustomer;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// DELETE /api/customers/{id} through the whole application, against PostgreSQL
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class CustomerCloseTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private CustomerRepository customerRepository;

    private Long anaId;

    @BeforeEach
    void saveAna() {
        customerRepository.deleteAll();
        anaId = customerRepository.save(ana()).getId();
    }

    // The row stays: GET still answers 200 and shows when the customer was closed
    @Test
    void close_keepsTheCustomerAndShowsWhenItWasClosed() throws Exception {
        mockMvc.perform(delete("/api/customers/{id}", anaId).with(asCustomer(anaId)))
                .andExpect(status().isNoContent());

        assertNotNull(customerRepository.findById(anaId).orElseThrow().getClosedAt());
        mockMvc.perform(get("/api/customers/{id}", anaId).with(asCustomer(anaId)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.closedAt").isNotEmpty());
    }

    @Test
    void close_twice_answers204AgainAndKeepsTheFirstDate() throws Exception {
        mockMvc.perform(delete("/api/customers/{id}", anaId).with(asCustomer(anaId))).andExpect(status().isNoContent());
        OffsetDateTime firstClose = customerRepository.findById(anaId).orElseThrow().getClosedAt();

        mockMvc.perform(delete("/api/customers/{id}", anaId).with(asCustomer(anaId))).andExpect(status().isNoContent());

        assertEquals(firstClose, customerRepository.findById(anaId).orElseThrow().getClosedAt());
    }

    @Test
    void patch_afterClosing_returns409() throws Exception {
        mockMvc.perform(delete("/api/customers/{id}", anaId).with(asCustomer(anaId))).andExpect(status().isNoContent());

        mockMvc.perform(patch("/api/customers/{id}", anaId).with(asCustomer(anaId))
                        .contentType("application/json-patch+json")
                        .content("""
                                [{"op": "replace", "path": "/phone", "value": "611111111"}]
                                """))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value("Customer " + anaId + " is closed"));
    }

    @Test
    void close_unknownCustomer_returns404() throws Exception {
        mockMvc.perform(delete("/api/customers/{id}", anaId + 1000).with(asAdmin()))
                .andExpect(status().isNotFound());
    }

    // Saved straight through the repository: these tests are about closing, not registering
    private static Customer ana() {
        Customer customer = new Customer();
        customer.setDocumentType(DocumentType.DNI);
        customer.setDocumentCountry("ES");
        customer.setDocumentNumber("11111111H");
        customer.setPasswordHash("not-a-real-hash");
        customer.setFirstName("Ana");
        customer.setFirstSurname("García");
        customer.setEmail("ana@example.com");
        customer.setPhone("600000000");
        customer.setAddress("Rúa do Vilar 1");
        customer.setBirthDate(LocalDate.of(1990, 5, 17));
        return customer;
    }
}
