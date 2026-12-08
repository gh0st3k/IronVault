package ghostek.ironvault.common.ratelimit;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import io.github.bucket4j.Bandwidth;
import io.github.bucket4j.Bucket;
import io.github.bucket4j.ConsumptionProbe;
import io.github.bucket4j.TimeMeter;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher;
import org.springframework.security.web.util.matcher.RequestMatcher;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.TimeUnit;

// Slows down password guessing and runaway clients (course page 30, implementation A). A filter runs before the
// request reaches Spring MVC, so a refused request never gets its JSON read or a controller called. As a
// @Component, Spring Boot adds it to the servlet filters after Spring Security's chain, so the caller of a
// transfer is already known here
@Component
public class RateLimitFilter extends OncePerRequestFilter {

    // The four limited routes, matched the way Spring Security and Spring MVC match a path: decoded first.
    // Comparing getRequestURI() with a literal is not enough: it is the path as the client wrote it, and
    // "/api/auth/%6Cogin" still reaches the login ("%6C" is "l") while looking like another route
    private static final RequestMatcher LOGIN =
            PathPatternRequestMatcher.pathPattern(HttpMethod.POST, "/api/auth/login");
    private static final RequestMatcher TRANSFER =
            PathPatternRequestMatcher.pathPattern(HttpMethod.POST, "/api/transfers");
    // Only POST registers: listing customers (GET) is not limited
    private static final RequestMatcher REGISTER =
            PathPatternRequestMatcher.pathPattern(HttpMethod.POST, "/api/customers");
    // Only POST asks for a statement and starts its job; the list, reading one and deleting one are not limited
    private static final RequestMatcher STATEMENT =
            PathPatternRequestMatcher.pathPattern(HttpMethod.POST, "/api/accounts/{iban}/statements");

    // Not a standard header, but the name course page 30 uses
    private static final String REMAINING = "X-Rate-Limit-Remaining";

    // One token bucket per client and route. The buckets live in this instance's memory: with several
    // instances of the API each would count on its own, and a shared store (Redis, for example) would be needed.
    // A Caffeine cache as on course page 30, so a client idle for an hour is forgotten instead of kept forever
    private final Cache<String, Bucket> buckets = Caffeine.newBuilder()
            .maximumSize(100_000)
            .expireAfterAccess(Duration.ofHours(1))
            .build();
    private final long loginPerMinute;
    private final long transfersPerMinute;
    private final long registrationsPerMinute;
    private final long statementsPerMinute;
    private final long statementsPerDay;
    private final JsonMapper jsonMapper;
    private final TimeMeter timeMeter;

    // @Value reads the limits from application.properties, so tests and the demo can change them
    public RateLimitFilter(@Value("${app.rate-limit.login-per-minute}") long loginPerMinute,
                           @Value("${app.rate-limit.transfers-per-minute}") long transfersPerMinute,
                           @Value("${app.rate-limit.registrations-per-minute}") long registrationsPerMinute,
                           @Value("${app.rate-limit.statements-per-minute}") long statementsPerMinute,
                           @Value("${app.rate-limit.statements-per-day}") long statementsPerDay,
                           JsonMapper jsonMapper, ObjectProvider<TimeMeter> timeMeter) {
        this.loginPerMinute = loginPerMinute;
        this.transfersPerMinute = transfersPerMinute;
        this.registrationsPerMinute = registrationsPerMinute;
        this.statementsPerMinute = statementsPerMinute;
        this.statementsPerDay = statementsPerDay;
        this.jsonMapper = jsonMapper;
        // The system clock unless a TimeMeter bean exists: only the tests of the limits declare one, to stop time
        this.timeMeter = timeMeter.getIfAvailable(() -> TimeMeter.SYSTEM_MILLISECONDS);
    }

    // Only the login, new transfers, registrations and statement requests are limited; every other request skips
    // the filter
    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return !isLogin(request) && !isTransfer(request) && !isRegister(request) && !isStatement(request);
    }

    // The login is keyed by the client's IP: nobody is logged in yet. getRemoteAddr and not the
    // X-Forwarded-For header, which any client can write to get a fresh bucket. When a trusted proxy forwarded
    // the request, Tomcat's RemoteIpValve (server.forward-headers-strategy=native) has already put the client's
    // address in getRemoteAddr, and X-Forwarded-Proto and X-Forwarded-Host in the scheme and host that build
    // the Location headers. A transfer is keyed by the token's subject, so
    // one customer cannot use up the limit of others behind the same address. A registration has no caller either,
    // so it is keyed by the IP like the login, in a bucket of its own: each one costs an Argon2id hash. A statement
    // request starts a job on another thread; it is keyed by the caller like a transfer, one bucket for all their
    // accounts, and never shares tokens with the other three. Its bucket also holds a daily quota (course page 30:
    // a rate limit stops bursts, a quota stops steady use): a request needs a token from both, and the one probe
    // gives the 429, Retry-After and X-Rate-Limit-Remaining of whichever runs out first
    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        Bucket bucket;
        if (isLogin(request)) {
            bucket = bucket("login:" + request.getRemoteAddr(), perMinute(loginPerMinute));
        } else if (isRegister(request)) {
            bucket = bucket("register:" + request.getRemoteAddr(), perMinute(registrationsPerMinute));
        } else if (isStatement(request)) {
            bucket = bucket("statement:" + caller(request), perMinute(statementsPerMinute),
                    perDay(statementsPerDay));
        } else {
            bucket = bucket("transfer:" + caller(request), perMinute(transfersPerMinute));
        }
        ConsumptionProbe probe = bucket.tryConsumeAndReturnRemaining(1);
        // The requests left after this one, as course page 30 shows. Set before the chain goes on: once the
        // controller has written the body, the headers may already be sent
        response.setHeader(REMAINING, String.valueOf(probe.getRemainingTokens()));
        if (probe.isConsumed()) {
            chain.doFilter(request, response);
            return;
        }
        refuse(request, response, probe);
    }

    // get creates the bucket on the first request of a client, once, even with requests at the same time, with
    // every limit given; each request takes one token from each of them
    private Bucket bucket(String key, Bandwidth... limits) {
        return buckets.get(key, k -> {
            var builder = Bucket.builder().withCustomTimePrecision(timeMeter);
            for (Bandwidth limit : limits) {
                builder.addLimit(limit);
            }
            return builder.build();
        });
    }

    // As many tokens as requests allowed per minute; greedy refill puts them back little by little over the minute
    private static Bandwidth perMinute(long requests) {
        return Bandwidth.builder().capacity(requests).refillGreedy(requests, Duration.ofMinutes(1)).build();
    }

    // A quota, as course page 30 builds it: refillIntervally gives the whole day's tokens back at once when the day
    // has passed, instead of a few every hour
    private static Bandwidth perDay(long requests) {
        return Bandwidth.builder().capacity(requests).refillIntervally(requests, Duration.ofDays(1)).build();
    }

    // 429 with Retry-After: the seconds until the next token, at least 1. The body is a Problem Detail like
    // every other error; this runs outside Spring MVC, so @RestControllerAdvice cannot write it
    private void refuse(HttpServletRequest request, HttpServletResponse response, ConsumptionProbe probe)
            throws IOException {
        long seconds = retryAfterSeconds(probe.getNanosToWaitForRefill());
        Map<String, Object> problem = new LinkedHashMap<>();
        problem.put("title", "Too many requests");
        problem.put("status", HttpStatus.TOO_MANY_REQUESTS.value());
        problem.put("detail", "Too many attempts. Try again in " + seconds + " seconds");
        problem.put("instance", request.getRequestURI());

        response.setStatus(HttpStatus.TOO_MANY_REQUESTS.value());
        response.setHeader(HttpHeaders.RETRY_AFTER, String.valueOf(seconds));
        response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
        jsonMapper.writeValue(response.getOutputStream(), problem);
    }

    // Rounded up: rounding down would tell a client to come back a fraction of a second too early, and a client
    // that obeys the header would get a second 429
    static long retryAfterSeconds(long nanosToWait) {
        long seconds = TimeUnit.NANOSECONDS.toSeconds(nanosToWait + TimeUnit.SECONDS.toNanos(1) - 1);
        return Math.max(1, seconds);
    }

    // Spring Security already refused a transfer or a statement request without a valid token, so there is always
    // a caller here; the IP is only a fallback
    private static String caller(HttpServletRequest request) {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        return authentication != null ? "sub:" + authentication.getName() : "ip:" + request.getRemoteAddr();
    }

    private static boolean isLogin(HttpServletRequest request) {
        return LOGIN.matches(request);
    }

    private static boolean isTransfer(HttpServletRequest request) {
        return TRANSFER.matches(request);
    }

    private static boolean isRegister(HttpServletRequest request) {
        return REGISTER.matches(request);
    }

    private static boolean isStatement(HttpServletRequest request) {
        return STATEMENT.matches(request);
    }
}
