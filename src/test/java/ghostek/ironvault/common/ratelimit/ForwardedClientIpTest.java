package ghostek.ironvault.common.ratelimit;

import ghostek.ironvault.TestcontainersConfiguration;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;

import static org.assertj.core.api.Assertions.assertThat;

// A real server on a random port, because MockMvc has no Tomcat and so no RemoteIpValve. The test client connects
// from 127.0.0.1, which is one of the trusted proxy addresses, so it plays the part of nginx. The login limit is 2
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = "app.rate-limit.login-per-minute=2")
@Import(TestcontainersConfiguration.class)
class ForwardedClientIpTest {

    private static final String WRONG_LOGIN = "{\"email\": \"nobody@example.com\", \"password\": \"Wrong-password-1\"}";

    @LocalServerPort
    private int port;

    private final HttpClient client = HttpClient.newHttpClient();

    // Each client address has its own bucket, even though every request arrives from the same proxy
    @Test
    void login_behindATrustedProxy_countsEachForwardedClient() throws Exception {
        assertThat(login("203.0.113.10")).isEqualTo(401);
        assertThat(login("203.0.113.10")).isEqualTo(401);
        assertThat(login("203.0.113.10")).isEqualTo(429);

        assertThat(login("203.0.113.11")).isEqualTo(401);
    }

    // Without the header the address of the connection is the client, as before
    @Test
    void login_withoutTheHeader_countsTheConnectionAddress() throws Exception {
        assertThat(login(null)).isEqualTo(401);
        assertThat(login(null)).isEqualTo(401);
        assertThat(login(null)).isEqualTo(429);
    }

    private int login(String forwardedFor) throws Exception {
        HttpRequest.Builder request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/auth/login"))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(WRONG_LOGIN));
        if (forwardedFor != null) {
            request.header("X-Forwarded-For", forwardedFor);
        }
        return client.send(request.build(), HttpResponse.BodyHandlers.discarding()).statusCode();
    }
}
