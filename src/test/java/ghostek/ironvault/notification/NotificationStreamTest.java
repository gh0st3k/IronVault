package ghostek.ironvault.notification;

import com.jayway.jsonpath.JsonPath;
import ghostek.ironvault.TestcontainersConfiguration;
import ghostek.ironvault.account.AccountRepository;
import ghostek.ironvault.auth.JwtService;
import ghostek.ironvault.card.CardRepository;
import ghostek.ironvault.customer.Customer;
import ghostek.ironvault.customer.CustomerRepository;
import ghostek.ironvault.customer.DocumentType;
import ghostek.ironvault.transaction.TransactionRepository;
import ghostek.ironvault.transaction.TransferRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.math.BigDecimal;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;

import static ghostek.ironvault.common.security.TestTokens.asCustomer;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// The stream through a real server: the browser keeps a connection open, so MockMvc is not enough. A real
// token goes in the Authorization header, as the web app sends it with fetch(). The transfers themselves
// are made through MockMvc, in the same application, so they publish to the same streams
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class NotificationStreamTest {

    @LocalServerPort
    private int port;

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JwtService jwtService;

    @Autowired
    private JwtEncoder jwtEncoder;

    @Autowired
    private CustomerRepository customerRepository;

    @Autowired
    private AccountRepository accountRepository;

    @Autowired
    private TransactionRepository transactionRepository;

    @Autowired
    private TransferRepository transferRepository;

    @Autowired
    private CardRepository cardRepository;

    @Autowired
    private NotificationService notificationService;

    // Put in the queue when the server ends a stream
    private static final String CLOSED = "<closed by the server>";

    private final HttpClient http = HttpClient.newHttpClient();

    private final List<Stream<String>> openStreams = new ArrayList<>();

    @AfterEach
    void closeStreamsAndDeleteMoney() {
        openStreams.forEach(Stream::close);
        transactionRepository.deleteAll();
        transferRepository.deleteAll();
        cardRepository.deleteAll();
        accountRepository.deleteAll();
    }

    @Test
    void transfer_theReceiverAndTheSenderEachGetTheirEvent() throws Exception {
        long ana = saveCustomer();
        long bea = saveCustomer();
        String from = openAccount(ana);
        String to = openAccount(bea);
        deposit(ana, from, "100.00");
        BlockingQueue<String> anaStream = openStream(tokenOf(ana));
        BlockingQueue<String> beaStream = openStream(tokenOf(bea));
        assertThat(nextEvent(anaStream).name()).isEqualTo("connected");
        assertThat(nextEvent(beaStream).name()).isEqualTo("connected");

        long transferId = transfer(ana, from, to, "25.00");

        Event received = nextEvent(beaStream);
        assertThat(received.name()).isEqualTo("transfer-received");
        assertThat(((Number) JsonPath.read(received.data(), "$.transferId")).longValue()).isEqualTo(transferId);
        assertThat((String) JsonPath.read(received.data(), "$.fromIban")).isEqualTo(from);
        assertThat((String) JsonPath.read(received.data(), "$.toIban")).isEqualTo(to);
        assertThat(new BigDecimal(JsonPath.read(received.data(), "$.amount").toString()))
                .isEqualByComparingTo("25.00");
        assertThat((String) JsonPath.read(received.data(), "$.currency")).isEqualTo("EUR");

        Event sent = nextEvent(anaStream);
        assertThat(sent.name()).isEqualTo("transfer-sent");
        assertThat(((Number) JsonPath.read(sent.data(), "$.transferId")).longValue()).isEqualTo(transferId);
    }

    // Absence is shown by order: the first event a customer sees after a transfer that is not theirs, or
    // one that was refused, is a later transfer of their own
    @Test
    void transfer_othersAndRefusedTransfers_sendNothing() throws Exception {
        long ana = saveCustomer();
        long bea = saveCustomer();
        long eve = saveCustomer();
        String anaAccount = openAccount(ana);
        String beaAccount = openAccount(bea);
        String eveAccount = openAccount(eve);
        deposit(ana, anaAccount, "100.00");
        BlockingQueue<String> eveStream = openStream(tokenOf(eve));
        BlockingQueue<String> beaStream = openStream(tokenOf(bea));
        nextEvent(eveStream);
        nextEvent(beaStream);

        transfer(ana, anaAccount, beaAccount, "10.00");
        mockMvc.perform(post("/api/transfers").with(asCustomer(ana))
                        .header("Idempotency-Key", UUID.randomUUID())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(transferBody(anaAccount, beaAccount, "1000.00")))
                .andExpect(status().isUnprocessableContent());
        long toEve = transfer(ana, anaAccount, eveAccount, "5.00");
        long toBea = transfer(ana, anaAccount, beaAccount, "7.00");

        Event eveFirst = nextEvent(eveStream);
        assertThat(((Number) JsonPath.read(eveFirst.data(), "$.transferId")).longValue()).isEqualTo(toEve);
        nextEvent(beaStream);
        Event beaSecond = nextEvent(beaStream);
        assertThat(((Number) JsonPath.read(beaSecond.data(), "$.transferId")).longValue()).isEqualTo(toBea);
    }

    // The scheduler calls it every 20 seconds; called here directly so the test does not wait
    @Test
    void heartbeat_writesACommentOnEveryOpenStream() throws Exception {
        long ana = saveCustomer();
        BlockingQueue<String> stream = openStream(tokenOf(ana));
        nextEvent(stream);

        notificationService.heartbeat();

        assertThat(stream.poll(10, TimeUnit.SECONDS)).isEqualTo(":heartbeat");
    }

    // A sixth stream of the same customer closes the oldest one; the others stay open
    @Test
    void subscribe_aSixthStream_closesTheOldest() throws Exception {
        long ana = saveCustomer();
        List<BlockingQueue<String>> streams = new ArrayList<>();
        for (int i = 0; i < NotificationService.MAX_STREAMS_PER_CUSTOMER + 1; i++) {
            BlockingQueue<String> stream = openStream(tokenOf(ana));
            nextEvent(stream);
            streams.add(stream);
        }

        String oldest = streams.getFirst().poll(10, TimeUnit.SECONDS);
        while ("".equals(oldest)) {
            oldest = streams.getFirst().poll(10, TimeUnit.SECONDS);
        }
        assertThat(oldest).isEqualTo(CLOSED);
        notificationService.heartbeat();
        assertThat(streams.get(1).poll(10, TimeUnit.SECONDS)).isEqualTo(":heartbeat");
    }

    // A stream lives as long as the token that opened it: after that the client has to come back with a
    // valid token, so an expired session stops receiving events
    @Test
    void stream_endsWhenItsTokenExpires() throws Exception {
        long ana = saveCustomer();
        Instant now = Instant.now();
        JwtClaimsSet claims = JwtClaimsSet.builder()
                .issuer(JwtService.ISSUER)
                .issuedAt(now)
                .expiresAt(now.plusSeconds(2))
                .subject(String.valueOf(ana))
                .claim("roles", List.of("CUSTOMER"))
                .build();
        String shortToken = jwtEncoder.encode(JwtEncoderParameters.from(
                JwsHeader.with(MacAlgorithm.HS256).build(), claims)).getTokenValue();
        BlockingQueue<String> stream = openStream(shortToken);
        nextEvent(stream);

        String line = stream.poll(10, TimeUnit.SECONDS);
        while ("".equals(line) || ":heartbeat".equals(line)) {
            line = stream.poll(10, TimeUnit.SECONDS);
        }
        assertThat(line).isEqualTo(CLOSED);
    }

    @Test
    void stream_withoutToken_returns401_asAdmin_returns403() throws Exception {
        assertThat(statusOf(null)).isEqualTo(401);
        assertThat(statusOf(jwtService.generateToken("admin", List.of("ADMIN")))).isEqualTo(403);
    }

    private int statusOf(String token) throws Exception {
        HttpRequest.Builder request = HttpRequest.newBuilder(streamUri()).header("Accept", "text/event-stream");
        if (token != null) {
            request.header("Authorization", "Bearer " + token);
        }
        return http.send(request.build(), HttpResponse.BodyHandlers.discarding()).statusCode();
    }

    // ofLines() hands the body over line by line while the connection stays open; a virtual thread copies
    // the lines into a queue that the test reads with a timeout
    private BlockingQueue<String> openStream(String token) throws Exception {
        HttpRequest request = HttpRequest.newBuilder(streamUri())
                .header("Accept", "text/event-stream")
                .header("Authorization", "Bearer " + token)
                .build();
        HttpResponse<Stream<String>> response = http.send(request, HttpResponse.BodyHandlers.ofLines());
        assertThat(response.statusCode()).isEqualTo(200);
        openStreams.add(response.body());
        BlockingQueue<String> lines = new LinkedBlockingQueue<>();
        Thread.ofVirtual().start(() -> {
            try {
                response.body().forEach(lines::add);
                lines.add(CLOSED);
            } catch (RuntimeException closed) {
                // the test closed the stream
            }
        });
        return lines;
    }

    private record Event(String name, String data) {
    }

    // One server-sent event: "event:" and "data:" lines up to a blank line. Comment lines (":heartbeat")
    // are skipped
    private static Event nextEvent(BlockingQueue<String> lines) throws InterruptedException {
        String name = null;
        StringBuilder data = new StringBuilder();
        while (true) {
            String line = lines.poll(10, TimeUnit.SECONDS);
            assertThat(line).as("an event within 10 seconds").isNotNull().isNotEqualTo(CLOSED);
            if (line.isEmpty()) {
                if (name != null || !data.isEmpty()) {
                    return new Event(name, data.toString());
                }
            } else if (line.startsWith("event:")) {
                name = line.substring("event:".length()).strip();
            } else if (line.startsWith("data:")) {
                data.append(line.substring("data:".length()).strip());
            }
        }
    }

    private URI streamUri() {
        return URI.create("http://localhost:" + port + "/api/notifications/stream");
    }

    private String tokenOf(long customerId) {
        return jwtService.generateToken(String.valueOf(customerId), List.of("CUSTOMER"));
    }

    private long transfer(long customerId, String from, String to, String amount) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/transfers").with(asCustomer(customerId))
                        .header("Idempotency-Key", UUID.randomUUID())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(transferBody(from, to, amount)))
                .andExpect(status().isCreated())
                .andReturn();
        return ((Number) JsonPath.read(result.getResponse().getContentAsString(), "$.id")).longValue();
    }

    private static String transferBody(String from, String to, String amount) {
        return "{\"fromIban\": \"%s\", \"toIban\": \"%s\", \"amount\": %s}".formatted(from, to, amount);
    }

    private void deposit(long customerId, String iban, String amount) throws Exception {
        mockMvc.perform(post("/api/accounts/{iban}/deposits", iban).with(asCustomer(customerId))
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

    private long saveCustomer() {
        String unique = UUID.randomUUID().toString().replace("-", "").substring(0, 12).toUpperCase(Locale.ROOT);
        Customer customer = new Customer();
        customer.setDocumentType(DocumentType.PASSPORT);
        customer.setDocumentCountry("PT");
        customer.setDocumentNumber(unique);
        customer.setPasswordHash("not-a-real-hash");
        customer.setFirstName("Ana");
        customer.setFirstSurname("Silva");
        customer.setEmail(unique.toLowerCase(Locale.ROOT) + "@example.com");
        customer.setPhone("600000000");
        customer.setAddress("Rua Augusta 10");
        customer.setBirthDate(LocalDate.of(1990, 5, 17));
        return customerRepository.save(customer).getId();
    }
}
