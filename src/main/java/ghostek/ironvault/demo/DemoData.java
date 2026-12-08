package ghostek.ironvault.demo;

import ghostek.ironvault.account.AccountCurrency;
import ghostek.ironvault.account.AccountService;
import ghostek.ironvault.account.AccountType;
import ghostek.ironvault.account.dto.AccountRequest;
import ghostek.ironvault.card.CardService;
import ghostek.ironvault.customer.CustomerService;
import ghostek.ironvault.customer.DocumentType;
import ghostek.ironvault.customer.dto.CustomerRequest;
import ghostek.ironvault.transaction.TransactionService;
import ghostek.ironvault.transaction.TransferService;
import ghostek.ironvault.transaction.dto.MovementRequest;
import ghostek.ironvault.transaction.dto.TransferRequest;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;

// A bank that looks used, the same at every start, for the presentation. Only with the demo profile
// (@Profile), and only once: if Ana is there, the data is there. Everything goes through the services, acting
// as each customer, so the rules, the ledger and the events are the real ones
@Slf4j
@Component
@Profile("demo")
@RequiredArgsConstructor
public class DemoData implements ApplicationRunner {

    static final String ANA_EMAIL = "ana@ironvault.example";

    private final CustomerService customerService;
    private final AccountService accountService;
    private final CardService cardService;
    private final TransactionService transactionService;
    private final TransferService transferService;
    private final JdbcTemplate jdbc;
    private final TransactionTemplate transactionTemplate;

    // The demo logins are in the README, so this password is public. A run that others can reach sets
    // DEMO_PASSWORD (application.properties) and the customers are created with that one instead
    @Value("${app.demo.password}")
    private String password;

    // One "today" for the whole seed, so a seed that runs across midnight keeps its order. Then the day being
    // written (days ago, oldest first) and how many movements that day already has
    private OffsetDateTime today;
    private int day = Integer.MAX_VALUE;
    private int movementOfDay;

    // The moment given to each demo transfer, to give the same one to its audit line
    private record DatedTransfer(long id, OffsetDateTime moment) {
    }

    private final List<DatedTransfer> datedTransfers = new ArrayList<>();

    @Override
    public void run(ApplicationArguments args) {
        if (customerService.findByEmail(ANA_EMAIL).isPresent()) {
            log.info("Demo data already loaded");
            return;
        }
        // Customers but no Ana: a database used for something else. Its documents or emails could collide with
        // the demo ones and stop the application, so the demo data goes only into an empty database
        long customers = jdbc.queryForObject("select count(*) from customers", Long.class);
        if (customers > 0) {
            log.warn("Demo data not loaded: the database already has {} customers. To start from an empty one: "
                    + "docker compose --profile app down -v", customers);
            return;
        }
        // One transaction for the whole seed: the services' @Transactional methods join it (REQUIRED), so a
        // failure halfway leaves nothing behind, and the check above can trust that Ana means everything
        transactionTemplate.executeWithoutResult(status -> seed());
        dateAuditLines();
        log.info("Demo data loaded: 3 customers, 5 accounts, 2 cards and a month of movements");
    }

    private void seed() {
        today = OffsetDateTime.now(ZoneOffset.UTC).truncatedTo(ChronoUnit.DAYS);
        long ana = register(DocumentType.DNI, "ES", "12345678Z", "Ana", "García", "López", ANA_EMAIL,
                "+34 600 111 222", "Rúa do Franco 12, Santiago de Compostela", LocalDate.of(1994, 3, 14));
        long bruno = register(DocumentType.PASSPORT, "PT", "P4821937", "Bruno", "Costa", null,
                "bruno@ironvault.example", "+351 912 345 678", "Rua de Santa Catarina 80, Porto",
                LocalDate.of(1991, 7, 2));
        long carla = register(DocumentType.NIE, "ES", "X1234567L", "Carla", "Méndez", "Rivas",
                "carla@ironvault.example", "+34 611 333 444", "Calle Mayor 5, Madrid", LocalDate.of(1998, 11, 23));

        String anaChecking = open(ana, AccountType.CHECKING, AccountCurrency.EUR);
        String anaSavings = open(ana, AccountType.SAVINGS, AccountCurrency.EUR);
        String brunoEuro = open(bruno, AccountType.CHECKING, AccountCurrency.EUR);
        String brunoDollar = open(bruno, AccountType.CHECKING, AccountCurrency.USD);
        String carlaChecking = open(carla, AccountType.CHECKING, AccountCurrency.EUR);
        as(ana, () -> cardService.issue(anaChecking));
        as(bruno, () -> cardService.issue(brunoEuro));

        // A month, oldest first: the dates are set from these days once everything is written
        deposit(30, ana, anaChecking, "2450.00", "Salary November");
        deposit(30, bruno, brunoEuro, "1980.00", "Salary November");
        deposit(30, carla, carlaChecking, "1620.00", "Salary November");
        deposit(30, bruno, brunoDollar, "500.00", "Freelance invoice 2026-11");
        withdraw(29, ana, anaChecking, "750.00", "Rent November");
        transfer(29, ana, anaChecking, anaSavings, "300.00", "Monthly savings");
        withdraw(27, bruno, brunoEuro, "64.30", "Supermarket");
        transfer(25, bruno, brunoEuro, anaChecking, "42.50", "Dinner at Casa Marcelo");
        withdraw(22, carla, carlaChecking, "120.00", "Electricity bill");
        transfer(22, carla, carlaChecking, brunoEuro, "35.00", "Concert tickets");
        withdraw(20, ana, anaChecking, "58.90", "Pharmacy");
        transfer(18, ana, anaChecking, carlaChecking, "400.00", "Flat deposit share");
        withdraw(15, bruno, brunoDollar, "45.00", "Software subscription");
        withdraw(12, ana, anaChecking, "82.15", "Supermarket");
        withdraw(12, carla, carlaChecking, "23.40", "Bookshop");
        transfer(9, bruno, brunoEuro, carlaChecking, "18.00", "Cinema");
        deposit(6, ana, anaSavings, "150.00", "Birthday gift");
        withdraw(4, bruno, brunoEuro, "230.00", "Train tickets");
        transfer(2, carla, carlaChecking, anaChecking, "25.00", "Lunch");
        withdraw(1, ana, anaChecking, "40.00", "Cash withdrawal");

        // The customers, their accounts and cards are older than the first salary. Only the rows made here
        OffsetDateTime joined = startOfDay(32);
        for (long customerId : List.of(ana, bruno, carla)) {
            jdbc.update("update customers set created_at = ? where id = ?", joined, customerId);
            jdbc.update("update accounts set created_at = ? where customer_id = ?", joined.plusDays(1), customerId);
            jdbc.update("update cards set created_at = ? where account_id in "
                    + "(select id from accounts where customer_id = ?)", joined.plusDays(1), customerId);
        }
    }

    private long register(DocumentType type, String country, String number, String firstName, String firstSurname,
                          String secondSurname, String email, String phone, String address, LocalDate birthDate) {
        return customerService.registerCustomer(new CustomerRequest(type, country, number, password, password,
                firstName, firstSurname, secondSurname, email, phone, address, birthDate)).id();
    }

    private String open(long customerId, AccountType type, AccountCurrency currency) {
        return as(customerId, () -> accountService.open(customerId, new AccountRequest(type, currency)).iban());
    }

    private void deposit(int daysAgo, long customerId, String iban, String amount, String description) {
        long id = as(customerId, () -> transactionService.deposit(iban, null, movement(amount, description)).id());
        jdbc.update("update transactions set created_at = ? where id = ?", nextMoment(daysAgo), id);
    }

    private void withdraw(int daysAgo, long customerId, String iban, String amount, String description) {
        long id = as(customerId, () -> transactionService.withdraw(iban, null, movement(amount, description)).id());
        jdbc.update("update transactions set created_at = ? where id = ?", nextMoment(daysAgo), id);
    }

    // The transfer and its two ledger rows share one moment, as they share one database transaction
    private void transfer(int daysAgo, long customerId, String from, String to, String amount, String description) {
        long id = as(customerId, () -> transferService.transfer(UUID.randomUUID(),
                new TransferRequest(from, to, new BigDecimal(amount), description)).id());
        OffsetDateTime moment = nextMoment(daysAgo);
        jdbc.update("update transfers set created_at = ? where id = ?", moment, id);
        jdbc.update("update transactions set created_at = ? where transfer_id = ?", moment, id);
        datedTransfers.add(new DatedTransfer(id, moment));
    }

    // The audit lines are written by an @Async listener after the seed commits, with the current time. Wait
    // for them (a few seconds at most), then give each the date of its transfer so the log matches the history
    private void dateAuditLines() {
        List<Long> ids = datedTransfers.stream().map(DatedTransfer::id).toList();
        for (int attempt = 0; attempt < 100; attempt++) {
            long lines = jdbc.queryForObject("select count(*) from audit_log where transfer_id = any (?)",
                    Long.class, (Object) ids.toArray(Long[]::new));
            if (lines >= ids.size()) {
                break;
            }
            try {
                Thread.sleep(100);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                break;
            }
        }
        for (DatedTransfer transfer : datedTransfers) {
            jdbc.update("update audit_log set completed_at = ?, recorded_at = ? where transfer_id = ?",
                    transfer.moment(), transfer.moment(), transfer.id());
        }
    }

    private static MovementRequest movement(String amount, String description) {
        return new MovementRequest(new BigDecimal(amount), description);
    }

    // Movements of the same day an hour and a half apart from 09:00, so their times follow their ids
    private OffsetDateTime nextMoment(int daysAgo) {
        if (daysAgo != day) {
            day = daysAgo;
            movementOfDay = 0;
        }
        return startOfDay(daysAgo).plusHours(9).plusMinutes(97L * movementOfDay++);
    }

    private OffsetDateTime startOfDay(int daysAgo) {
        return today.minusDays(daysAgo);
    }

    // The services check who is calling (@PreAuthorize): run the call as that customer, as a token would,
    // with their id as the name and the CUSTOMER role, and leave no one logged in afterwards
    private static <T> T as(long customerId, Supplier<T> call) {
        SecurityContext context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(UsernamePasswordAuthenticationToken.authenticated(String.valueOf(customerId),
                null, List.of(new SimpleGrantedAuthority("ROLE_CUSTOMER"))));
        SecurityContextHolder.setContext(context);
        try {
            return call.get();
        } finally {
            SecurityContextHolder.clearContext();
        }
    }
}
