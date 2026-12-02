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
import java.util.Locale;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class CustomerListTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private CustomerRepository customerRepository;

    @BeforeEach
    void cleanDatabase() {
        customerRepository.deleteAll();
    }

    @Test
    void list_firstPageOfTwo_returnsTheFirstTwoByIdAndTheTotals() throws Exception {
        saveAnaBeaAndCarla();

        mockMvc.perform(get("/api/customers").with(jwt()).param("size", "2"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(2))
                .andExpect(jsonPath("$.content[0].firstName").value("Ana"))
                .andExpect(jsonPath("$.content[1].firstName").value("Bea"))
                .andExpect(jsonPath("$.content[0].email").doesNotExist())
                .andExpect(jsonPath("$.content[0].passwordHash").doesNotExist())
                .andExpect(jsonPath("$.page.number").value(0))
                .andExpect(jsonPath("$.page.size").value(2))
                .andExpect(jsonPath("$.page.totalElements").value(3))
                .andExpect(jsonPath("$.page.totalPages").value(2));
    }

    @Test
    void list_secondPage_returnsTheRest() throws Exception {
        saveAnaBeaAndCarla();

        mockMvc.perform(get("/api/customers").with(jwt()).param("page", "1").param("size", "2"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(1))
                .andExpect(jsonPath("$.content[0].firstName").value("Carla"));
    }

    // Tema 3: an empty collection is 200 with no items, not 404
    @Test
    void list_noCustomers_returns200WithAnEmptyPage() throws Exception {
        mockMvc.perform(get("/api/customers").with(jwt()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content").isEmpty())
                .andExpect(jsonPath("$.page.totalElements").value(0));
    }

    // A bigger size is lowered to the maximum instead of loading the whole table in one answer
    @Test
    void list_sizeAboveTheMaximum_isLoweredTo100() throws Exception {
        mockMvc.perform(get("/api/customers").with(jwt()).param("size", "1000"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.page.size").value(100));
    }

    @Test
    void list_sortAskedByTheClient_isIgnored() throws Exception {
        saveAnaBeaAndCarla();

        mockMvc.perform(get("/api/customers").with(jwt()).param("sort", "firstName,desc"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].firstName").value("Ana"));
    }

    // Saved in this order, so their ids go up in the same order
    private void saveAnaBeaAndCarla() {
        customerRepository.save(customer("Ana", "11111111H"));
        customerRepository.save(customer("Bea", "22222222J"));
        customerRepository.save(customer("Carla", "33333333P"));
    }

    // Saved straight through the repository: these tests are about listing, not registering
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
