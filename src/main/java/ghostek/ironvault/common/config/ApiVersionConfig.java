package ghostek.ironvault.common.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.web.accept.StandardApiVersionDeprecationHandler;
import org.springframework.web.servlet.config.annotation.ApiVersionConfigurer;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import java.net.URI;
import java.time.ZonedDateTime;

// API versioning with Spring 7's native support (course page 21). The controllers only say which version a
// method serves (version = "2.0"); this one class decides where the version travels. Everything is here and
// nothing in application.properties, so the whole setup is read in one place
@Configuration
public class ApiVersionConfig implements WebMvcConfigurer {

    @Override
    public void configureApiVersioning(ApiVersionConfigurer configurer) {
        // Deprecation (RFC 9745), Sunset (RFC 8594) and a Link to the migration notes on every 1.0 answer.
        // This Spring version takes ZonedDateTime where the course page shows Instant.
        // Only under /api/: Spring MVC also serves the MCP server and the OpenAPI description, which have no
        // versions, and without the predicate their answers would announce an end too
        StandardApiVersionDeprecationHandler deprecationHandler = new StandardApiVersionDeprecationHandler();
        deprecationHandler.configureVersion("1.0")
                .setRequestPredicate(request -> request.getRequestURI().startsWith("/api/"))
                .setDeprecationDate(ZonedDateTime.parse("2026-12-09T00:00:00Z"))
                .setSunsetDate(ZonedDateTime.parse("2027-06-30T23:59:59Z"))
                .setSunsetLink(URI.create("https://github.com/gh0st3k/IronVault#api-versions"));

        // A client that sends no header, like the web app, keeps getting 1.0. A version no mapping serves is
        // 400 (InvalidApiVersionException)
        configurer
                .useRequestHeader("API-Version")
                .setDefaultVersion("1.0")
                .setVersionRequired(false)
                .setDeprecationHandler(deprecationHandler);
    }
}
