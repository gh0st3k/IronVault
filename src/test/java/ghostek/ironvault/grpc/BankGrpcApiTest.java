package ghostek.ironvault.grpc;

import com.jayway.jsonpath.JsonPath;
import ghostek.ironvault.TestcontainersConfiguration;
import ghostek.ironvault.account.AccountRepository;
import ghostek.ironvault.auth.JwtService;
import ghostek.ironvault.grpc.proto.Balance;
import ghostek.ironvault.grpc.proto.BankServiceGrpc;
import ghostek.ironvault.grpc.proto.GetBalanceRequest;
import ghostek.ironvault.transaction.TransactionRepository;
import io.grpc.ManagedChannel;
import io.grpc.ManagedChannelBuilder;
import io.grpc.Metadata;
import io.grpc.Status;
import io.grpc.StatusRuntimeException;
import io.grpc.stub.MetadataUtils;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.grpc.test.autoconfigure.LocalGrpcServerPort;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.util.List;
import java.util.Locale;
import java.util.UUID;

import static ghostek.ironvault.common.security.TestTokens.asCustomer;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// The gRPC server (course page 28, access layer 3): a real client over a real port, with the access token in
// the call's metadata. The accounts are made through MockMvc, like in the MCP test, and the tokens are signed by
// the application's own JwtService, so the whole path of a real login token is checked
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class BankGrpcApiTest {

    private static final Metadata.Key<String> AUTHORIZATION =
            Metadata.Key.of("authorization", Metadata.ASCII_STRING_MARSHALLER);

    private static final String SOME_IBAN = "ES8099990001450000000001";

    // The port the gRPC server got: the tests set it to 0, so the system picks a free one
    @LocalGrpcServerPort
    private int grpcPort;

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JwtService jwtService;

    @Autowired
    private TransactionRepository transactionRepository;

    @Autowired
    private AccountRepository accountRepository;

    private ManagedChannel channel;

    @BeforeEach
    void connect() {
        channel = ManagedChannelBuilder.forAddress("localhost", grpcPort).usePlaintext().build();
    }

    @AfterEach
    void cleanUp() {
        channel.shutdownNow();
        transactionRepository.deleteAll();
        accountRepository.deleteAll();
    }

    @Test
    void getBalance_owner_returnsIbanBalanceWithTwoDecimalsAndCurrency() throws Exception {
        long ana = registerCustomer();
        String iban = openAccount(ana);
        deposit(ana, iban, "120.5");

        Balance balance = stubWith(customerToken(ana)).getBalance(request(iban));

        assertThat(balance.getIban()).isEqualTo(iban);
        assertThat(balance.getBalance()).isEqualTo("120.50");
        assertThat(balance.getCurrency()).isEqualTo("EUR");
    }

    @Test
    void getBalance_anotherCustomersAccount_isPermissionDenied() throws Exception {
        long ana = registerCustomer();
        String iban = openAccount(ana);
        deposit(ana, iban, "120.50");
        BankServiceGrpc.BankServiceBlockingStub bruno = stubWith(customerToken(registerCustomer()));

        StatusRuntimeException error = catchThrowableOfType(StatusRuntimeException.class,
                () -> bruno.getBalance(request(iban)));

        assertThat(error.getStatus().getCode()).isEqualTo(Status.Code.PERMISSION_DENIED);
        assertThat(error.getMessage()).doesNotContain("120.50");
    }

    @Test
    void getBalance_admin_returnsTheBalanceOfAnyAccount() throws Exception {
        long ana = registerCustomer();
        String iban = openAccount(ana);
        deposit(ana, iban, "120.50");

        Balance balance = stubWith(adminToken()).getBalance(request(iban));

        assertThat(balance.getBalance()).isEqualTo("120.50");
    }

    @Test
    void getBalance_adminAndUnknownIban_isNotFound() {
        BankServiceGrpc.BankServiceBlockingStub admin = stubWith(adminToken());

        StatusRuntimeException error = catchThrowableOfType(StatusRuntimeException.class,
                () -> admin.getBalance(request("ES0000000000000000000000")));

        assertThat(error.getStatus().getCode()).isEqualTo(Status.Code.NOT_FOUND);
    }

    @Test
    void getBalance_withoutToken_isUnauthenticated() {
        BankServiceGrpc.BankServiceBlockingStub anonymous = BankServiceGrpc.newBlockingStub(channel);

        StatusRuntimeException error = catchThrowableOfType(StatusRuntimeException.class,
                () -> anonymous.getBalance(request(SOME_IBAN)));

        assertThat(error.getStatus().getCode()).isEqualTo(Status.Code.UNAUTHENTICATED);
    }

    @Test
    void getBalance_malformedToken_isUnauthenticated() {
        BankServiceGrpc.BankServiceBlockingStub broken = stubWith("not-a-token");

        StatusRuntimeException error = catchThrowableOfType(StatusRuntimeException.class,
                () -> broken.getBalance(request(SOME_IBAN)));

        assertThat(error.getStatus().getCode()).isEqualTo(Status.Code.UNAUTHENTICATED);
    }

    private static GetBalanceRequest request(String iban) {
        return GetBalanceRequest.newBuilder().setIban(iban).build();
    }

    // A client that sends "authorization: Bearer <token>" with every call
    private BankServiceGrpc.BankServiceBlockingStub stubWith(String token) {
        Metadata metadata = new Metadata();
        metadata.put(AUTHORIZATION, "Bearer " + token);
        return BankServiceGrpc.newBlockingStub(channel)
                .withInterceptors(MetadataUtils.newAttachHeadersInterceptor(metadata));
    }

    private String customerToken(long customerId) {
        return jwtService.generateToken(String.valueOf(customerId), List.of("CUSTOMER"));
    }

    private String adminToken() {
        return jwtService.generateToken("admin", List.of("ADMIN"));
    }

    private void deposit(long customerId, String iban, String amount) throws Exception {
        mockMvc.perform(post("/api/accounts/{iban}/deposits", iban)
                        .with(asCustomer(customerId))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"amount\": %s}".formatted(amount)))
                .andExpect(status().isCreated());
    }

    private String openAccount(long customerId) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/customers/{id}/accounts", customerId)
                        .with(asCustomer(customerId))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"type\": \"CHECKING\", \"currency\": \"EUR\"}"))
                .andExpect(status().isCreated())
                .andReturn();
        return JsonPath.read(result.getResponse().getContentAsString(), "$.iban");
    }

    private long registerCustomer() throws Exception {
        String unique = UUID.randomUUID().toString().replace("-", "").substring(0, 12).toUpperCase(Locale.ROOT);
        String body = """
                {
                  "documentType": "PASSPORT",
                  "documentCountry": "PT",
                  "documentNumber": "%s",
                  "password": "CorrectHorse42!",
                  "confirmPassword": "CorrectHorse42!",
                  "firstName": "Ana",
                  "firstSurname": "Silva",
                  "email": "%s@example.com",
                  "phone": "+351 910 000 000",
                  "address": "Rua Augusta 10, Lisboa",
                  "birthDate": "1990-05-17"
                }
                """.formatted(unique, unique.toLowerCase(Locale.ROOT));
        MvcResult result = mockMvc.perform(post("/api/customers")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isCreated())
                .andReturn();
        return ((Number) JsonPath.read(result.getResponse().getContentAsString(), "$.id")).longValue();
    }
}
