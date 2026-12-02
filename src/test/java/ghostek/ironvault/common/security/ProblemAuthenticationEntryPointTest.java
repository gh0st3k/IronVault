package ghostek.ironvault.common.security;

import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.authentication.InsufficientAuthenticationException;
import org.springframework.security.oauth2.server.resource.InvalidBearerTokenException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ProblemAuthenticationEntryPointTest {

    private final JsonMapper jsonMapper = JsonMapper.builder().build();
    private final ProblemAuthenticationEntryPoint entryPoint = new ProblemAuthenticationEntryPoint(jsonMapper);

    // No Authorization header at all: 401, the Bearer challenge and a problem body like any other error
    @Test
    void commence_noToken_answers401Problem() throws Exception {
        MockHttpServletResponse response = commence(new InsufficientAuthenticationException("Full authentication is required"));

        assertEquals(401, response.getStatus());
        assertTrue(response.getHeader("WWW-Authenticate").startsWith("Bearer"));
        assertEquals(MediaType.APPLICATION_PROBLEM_JSON_VALUE, response.getContentType());
        JsonNode body = jsonMapper.readTree(response.getContentAsString());
        assertEquals("Unauthorized", body.get("title").asString());
        assertEquals(401, body.get("status").asInt());
        assertEquals("A valid access token is required", body.get("detail").asString());
        assertEquals("/api/customers", body.get("instance").asString());
    }

    // A bad token: the header tells why (RFC 6750), the body stays the same for every cause
    @Test
    void commence_invalidToken_namesTheErrorInTheChallenge() throws Exception {
        MockHttpServletResponse response = commence(new InvalidBearerTokenException("Jwt expired"));

        assertEquals(401, response.getStatus());
        assertTrue(response.getHeader("WWW-Authenticate").contains("error=\"invalid_token\""));
        assertEquals("A valid access token is required",
                jsonMapper.readTree(response.getContentAsString()).get("detail").asString());
    }

    private MockHttpServletResponse commence(org.springframework.security.core.AuthenticationException e)
            throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/customers");
        MockHttpServletResponse response = new MockHttpServletResponse();
        entryPoint.commence(request, response, e);
        return response;
    }
}
