package ghostek.ironvault.common.security;

import com.nimbusds.jose.jwk.source.ImmutableSecret;
import ghostek.ironvault.auth.JwtService;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.argon2.Argon2PasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.oauth2.server.resource.authentication.JwtGrantedAuthoritiesConverter;
import org.springframework.security.oauth2.server.resource.authentication.JwtIssuerAuthenticationManagerResolver;
import org.springframework.security.oauth2.server.resource.web.BearerTokenResolver;
import org.springframework.security.oauth2.server.resource.web.DefaultBearerTokenResolver;
import org.springframework.security.web.SecurityFilterChain;
import tools.jackson.databind.json.JsonMapper;

import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;

// @EnableMethodSecurity turns on @PreAuthorize: the filter chain only says "needs a token", the rules about who
// may do what live on the service methods (course page 26)
@Configuration
@EnableMethodSecurity
public class SecurityConfig {

    // Every request carries its own access token (course page 26) and the server keeps no session. The one cookie
    // is the refresh token's, SameSite=Strict and only for /api/auth, so another site cannot make the browser
    // send it: CSRF protection can stay off. Open without a token: logging in, registering, the API docs, the health
    // check and Spring's error page. A failed public request is forwarded to /error, and without it there a
    // failed login would come back as 401 instead of its real error
    @Bean
    SecurityFilterChain securityFilterChain(HttpSecurity http, JwtAuthenticationConverter jwtAuthenticationConverter,
                                            JsonMapper jsonMapper,
                                            ObjectProvider<JwtIssuerAuthenticationManagerResolver> issuerResolver)
            throws Exception {
        SecurityProblemHandler problemHandler = new SecurityProblemHandler(jsonMapper);
        http
                .csrf(csrf -> csrf.disable())
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers(HttpMethod.POST, "/api/auth/login", "/api/auth/refresh", "/api/auth/logout",
                                "/api/customers").permitAll()
                        .requestMatchers("/v3/api-docs/**", "/swagger-ui/**", "/swagger-ui.html",
                                "/scalar", "/scalar/**").permitAll()
                        .requestMatchers("/actuator/health/**", "/error").permitAll()
                        .anyRequest().authenticated())
                // Spring's resource server checks the Bearer token of each request with our JwtDecoder bean. Its entry
                // point answers both a bad token and no token at all (401), its access denied handler a valid token
                // that may not do something (403)
                .oauth2ResourceServer(oauth2 -> {
                    oauth2.bearerTokenResolver(bearerTokenResolver())
                            .authenticationEntryPoint(problemHandler)
                            .accessDeniedHandler(problemHandler);
                    // With the profile keycloak the token's iss picks the decoder (KeycloakConfig); without it
                    // there is one issuer and the decoder bean checks every token. Spring accepts only one of the two
                    JwtIssuerAuthenticationManagerResolver byIssuer = issuerResolver.getIfAvailable();
                    if (byIssuer != null) {
                        oauth2.authenticationManagerResolver(byIssuer);
                    } else {
                        oauth2.jwt(jwt -> jwt.jwtAuthenticationConverter(jwtAuthenticationConverter));
                    }
                });
        return http.build();
    }

    // Login, refresh and logout never use the access token, and refresh and logout are called exactly when it
    // may have expired. permitAll alone is not enough: the resource server checks any Bearer header first and
    // would answer 401 to an expired one. Under /api/auth/ the header is simply not read
    private static BearerTokenResolver bearerTokenResolver() {
        DefaultBearerTokenResolver resolver = new DefaultBearerTokenResolver();
        return request -> request.getRequestURI().startsWith("/api/auth/") ? null : resolver.resolve(request);
    }

    // Argon2id hashes the passwords. 64 MiB and 3 passes are the second setting RFC 9106 recommends (it uses 4
    // lanes, one here), well above OWASP's minimum of 19 MiB and 2 passes. Every hash costs that memory, which
    // makes guessing on graphics cards slow; logins are rate limited, so nobody can use that cost to tire out
    // the server
    @Bean
    public PasswordEncoder passwordEncoder() {
        int saltLength = 16;
        int hashLength = 32;
        int parallelism = 1;
        int memory = 65536; // in KiB: 64 MiB
        int iterations = 3;

        return new Argon2PasswordEncoder(
                saltLength,
                hashLength,
                parallelism,
                memory,
                iterations
        );
    }

    // Signs the access tokens at login (course page 26): HS256 with a key only this application knows
    @Bean
    public JwtEncoder jwtEncoder(@Value("${app.jwt.secret}") String secret) {
        return new NimbusJwtEncoder(new ImmutableSecret<>(secretKey(secret)));
    }

    // Checks the signature, the expiry and the issuer of the token on each request. Only HS256 is accepted, so
    // a token that names another algorithm in its header is refused
    // @Primary: with the profile keycloak there is a second JwtDecoder, and what asks for "the" decoder (the gRPC
    // layer) keeps getting this one
    @Bean
    @Primary
    public JwtDecoder jwtDecoder(@Value("${app.jwt.secret}") String secret) {
        NimbusJwtDecoder decoder = NimbusJwtDecoder.withSecretKey(secretKey(secret))
                .macAlgorithm(MacAlgorithm.HS256)
                .build();
        decoder.setJwtValidator(JwtValidators.createDefaultWithIssuer(JwtService.ISSUER));
        return decoder;
    }

    // Turns the roles claim of a checked token into Spring authorities with the ROLE_ prefix (course page 26),
    // so @PreAuthorize("hasRole('ADMIN')") works. The name stays the subject: the customer id
    @Bean
    public JwtAuthenticationConverter jwtAuthenticationConverter() {
        JwtGrantedAuthoritiesConverter authoritiesConverter = new JwtGrantedAuthoritiesConverter();
        authoritiesConverter.setAuthoritiesClaimName("roles");
        authoritiesConverter.setAuthorityPrefix("ROLE_");

        JwtAuthenticationConverter jwtConverter = new JwtAuthenticationConverter();
        jwtConverter.setJwtGrantedAuthoritiesConverter(authoritiesConverter);
        return jwtConverter;
    }

    // HS256 needs a key of at least 256 bits (32 bytes). A shorter one stops the application at start-up
    // instead of failing at the first login
    private static SecretKey secretKey(String secret) {
        byte[] bytes = secret.getBytes(StandardCharsets.UTF_8);
        if (bytes.length < 32) {
            throw new IllegalStateException("app.jwt.secret must be at least 32 bytes long");
        }
        return new SecretKeySpec(bytes, "HmacSHA256");
    }
}
