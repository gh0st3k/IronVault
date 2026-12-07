package ghostek.ironvault.grpc;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.grpc.server.GlobalServerInterceptor;
import org.springframework.grpc.server.security.AuthenticationProcessInterceptor;
import org.springframework.grpc.server.security.GrpcSecurity;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;

// The security of the gRPC layer (course page 28): the same login token as REST, read from the "authorization"
// metadata of the call instead of an HTTP header. Spring gRPC's GrpcSecurity plays the role of the course's
// JwtGrpcInterceptor: it decodes the token with the application's JwtDecoder bean, turns it into an
// Authentication with our roles converter and puts it in the SecurityContextHolder, so @PreAuthorize on the
// services works as it does for REST and MCP
@Configuration
public class GrpcSecurityConfig {

    // @GlobalServerInterceptor makes this interceptor run before every gRPC service of the application.
    // Reflection and health (services named grpc.*) answer without a token: they only describe the contract,
    // which is public in the repository. Everything else needs a valid token: without one the call ends
    // UNAUTHENTICATED
    @Bean
    @GlobalServerInterceptor
    AuthenticationProcessInterceptor grpcSecurityInterceptor(GrpcSecurity grpc,
                                                             JwtAuthenticationConverter jwtAuthenticationConverter)
            throws Exception {
        return grpc
                .authorizeRequests(requests -> requests
                        .methods("grpc.*/*").permitAll()
                        .allRequests().authenticated())
                .oauth2ResourceServer(resourceServer -> resourceServer
                        .jwt(jwt -> jwt.jwtAuthenticationConverter(jwtAuthenticationConverter)))
                .build();
    }
}
