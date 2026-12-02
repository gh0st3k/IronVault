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
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.time.LocalDate;

import static ghostek.ironvault.common.security.TestTokens.asAdmin;
import static ghostek.ironvault.common.security.TestTokens.asCustomer;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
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

    @Test
    void get_ownRecord_asCustomer_returns200() throws Exception {
        mockMvc.perform(get("/api/customers/{id}", anaId).with(asCustomer(anaId)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(anaId));
    }

    @Test
    void get_anotherCustomer_asCustomer_returns403() throws Exception {
        mockMvc.perform(get("/api/customers/{id}", beaId).with(asCustomer(anaId)))
                .andExpect(status().isForbidden());
    }

    @Test
    void get_anyCustomer_asAdmin_returns200() throws Exception {
        mockMvc.perform(get("/api/customers/{id}", beaId).with(asAdmin()))
                .andExpect(status().isOk());
    }

    // An id that does not exist is not the customer's own either: 403, so a customer cannot find out which
    // ids exist. Only an admin sees the 404
    @Test
    void get_unknownId_asCustomer_returns403() throws Exception {
        mockMvc.perform(get("/api/customers/{id}", beaId + 1000).with(asCustomer(anaId)))
                .andExpect(status().isForbidden());
    }

    @Test
    void get_unknownId_asAdmin_returns404() throws Exception {
        mockMvc.perform(get("/api/customers/{id}", beaId + 1000).with(asAdmin()))
                .andExpect(status().isNotFound());
    }

    // Another customer's contact details stay as they were
    @Test
    void patch_anotherCustomer_asCustomer_returns403AndChangesNothing() throws Exception {
        mockMvc.perform(patchEmail(beaId, "taken.over@example.com").with(asCustomer(anaId)))
                .andExpect(status().isForbidden());

        assertEquals("bea@example.com", customerRepository.findById(beaId).orElseThrow().getEmail());
    }

    @Test
    void patch_anyCustomer_asAdmin_returns204() throws Exception {
        mockMvc.perform(patchEmail(beaId, "bea.new@example.com").with(asAdmin()))
                .andExpect(status().isNoContent());

        assertEquals("bea.new@example.com", customerRepository.findById(beaId).orElseThrow().getEmail());
    }

    @Test
    void delete_anotherCustomer_asCustomer_returns403AndKeepsItOpen() throws Exception {
        mockMvc.perform(delete("/api/customers/{id}", beaId).with(asCustomer(anaId)))
                .andExpect(status().isForbidden());

        assertFalse(customerRepository.findById(beaId).orElseThrow().isClosed());
    }

    @Test
    void delete_anyCustomer_asAdmin_returns204() throws Exception {
        mockMvc.perform(delete("/api/customers/{id}", beaId).with(asAdmin()))
                .andExpect(status().isNoContent());

        assertTrue(customerRepository.findById(beaId).orElseThrow().isClosed());
    }

    private static MockHttpServletRequestBuilder patchEmail(Long id, String email) {
        return patch("/api/customers/{id}", id)
                .contentType("application/json-patch+json")
                .content("""
                        [{"op": "replace", "path": "/email", "value": "%s"}]
                        """.formatted(email));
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
