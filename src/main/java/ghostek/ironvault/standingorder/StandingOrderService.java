package ghostek.ironvault.standingorder;

import ghostek.ironvault.account.Account;
import ghostek.ironvault.account.AccountClosed;
import ghostek.ironvault.account.AccountService;
import ghostek.ironvault.account.AccountStatus;
import ghostek.ironvault.account.Iban;
import ghostek.ironvault.common.exception.BusinessRuleException;
import ghostek.ironvault.common.exception.InvalidInputException;
import ghostek.ironvault.common.exception.InvalidPatchException;
import ghostek.ironvault.common.exception.ResourceNotFoundException;
import ghostek.ironvault.common.patch.JsonPatch;
import ghostek.ironvault.common.patch.JsonPatchOperation;
import ghostek.ironvault.standingorder.dto.PaymentDetails;
import ghostek.ironvault.standingorder.dto.StandingOrderRequest;
import ghostek.ironvault.standingorder.dto.StandingOrderResponse;
import jakarta.validation.Validator;
import lombok.RequiredArgsConstructor;
import org.springframework.context.event.EventListener;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

@Service
@RequiredArgsConstructor
public class StandingOrderService {

    // The only paths a PATCH may touch: the destination and the day stay as they were set up
    private static final Set<String> PAYMENT_PATHS = Set.of("/amount", "/description");

    private final StandingOrderRepository standingOrderRepository;
    // For PATCH, as in CustomerService.patchContact: the patch is applied to a JSON tree and checked with the rules
    private final JsonMapper jsonMapper;
    private final Validator validator;
    // Accounts belong to another module: we ask its service for the entity, never its repository
    private final AccountService accountService;

    // Only the owner sets up payments from an account, as only the owner moves its money (#55). The destination
    // gets the checks TransferService makes, with the same answers: a valid IBAN other than the source (400), an
    // account that exists (404), is ACTIVE and has the source's currency (409). An order that could never be
    // paid is refused now, instead of failing every month without anybody noticing
    @Transactional
    @PreAuthorize("@accountAccess.isOwner(#iban, authentication)")
    public StandingOrderResponse create(String iban, StandingOrderRequest request) {
        Account account = accountService.getEntityByIban(iban);
        String toIban = Iban.normalize(request.toIban());
        if (!Iban.isValid(toIban)) {
            throw new InvalidInputException("Destination IBAN " + toIban + " is not valid");
        }
        if (account.getIban().equals(toIban)) {
            throw new InvalidInputException("An account cannot pay a standing order to itself");
        }
        if (account.getStatus() == AccountStatus.CLOSED) {
            throw new BusinessRuleException("Account " + account.getIban() + " is closed");
        }
        Account destination = accountService.getEntityByIban(toIban);
        // The destination is usually someone else's: say it cannot receive, not what state it is in
        if (destination.getStatus() != AccountStatus.ACTIVE) {
            throw new BusinessRuleException("The destination account cannot receive money");
        }
        if (account.getCurrency() != destination.getCurrency()) {
            throw new BusinessRuleException("Account " + account.getIban() + " is in " + account.getCurrency()
                    + " and account " + toIban + " in " + destination.getCurrency()
                    + ": transfers need the same currency");
        }

        StandingOrder order = new StandingOrder();
        order.setAccount(account);
        order.setToIban(toIban);
        // Two decimals, like the column; setScale without rounding is safe after @Digits
        order.setAmount(request.amount().setScale(2));
        order.setDescription(StringUtils.hasText(request.description()) ? request.description().strip() : null);
        order.setDayOfMonth(request.dayOfMonth());
        order.setNextRunOn(firstRunOn(request.dayOfMonth(), LocalDate.now(ZoneOffset.UTC)));
        // createdAt is set by @CreationTimestamp
        return StandingOrderResponse.from(standingOrderRepository.save(order));
    }

    // The active orders, oldest first; [] when there are none. Owner or admin, like reading the account
    @Transactional(readOnly = true)
    @PreAuthorize("hasRole('ADMIN') or @accountAccess.isOwner(#iban, authentication)")
    public List<StandingOrderResponse> listByAccount(String iban) {
        Account account = accountService.getEntityByIban(iban);
        return standingOrderRepository.findByAccountIdAndCancelledAtIsNullOrderByIdAsc(account.getId()).stream()
                .map(StandingOrderResponse::from)
                .toList();
    }

    // The order behind the Location of create. The rule of cancelling it: the owner or an admin, and a customer
    // gets 403 even for an unknown id. A cancelled order is read too, with its cancelledAt: the row stays, so its
    // URL keeps answering. The transaction is needed because the response reads the IBAN of the LAZY account
    @Transactional(readOnly = true)
    @PreAuthorize("hasRole('ADMIN') or @standingOrderAccess.isOwner(#id, authentication)")
    public StandingOrderResponse getById(Long id) {
        return standingOrderRepository.findById(id)
                .map(StandingOrderResponse::from)
                .orElseThrow(() -> new ResourceNotFoundException("Standing order " + id + " not found"));
    }

    // Cancelling keeps the row, so the last run stays visible. Already cancelled: nothing changes and the
    // answer is the same, so repeating the DELETE is safe
    @Transactional
    @PreAuthorize("hasRole('ADMIN') or @standingOrderAccess.isOwner(#id, authentication)")
    public void cancel(Long id) {
        StandingOrder order = standingOrderRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Standing order " + id + " not found"));
        if (!order.isCancelled()) {
            // No save(): the order is managed, so Hibernate writes the change when the transaction commits
            order.setCancelledAt(OffsetDateTime.now(ZoneOffset.UTC));
        }
    }

    // JSON Patch (course page 15) on the amount and the description, the way patchContact does it for a customer.
    // Only the owner, as when setting one up. A cancelled order is never paid again, so it is not changed either
    // (409). The new amount is what the next payment sends; nextRunOn and the last run stay. No lock against the
    // job: a payment being made at this moment goes out with the amount it already read
    @Transactional
    @PreAuthorize("@standingOrderAccess.isOwner(#id, authentication)")
    public void patch(Long id, List<JsonPatchOperation> operations) {
        StandingOrder order = standingOrderRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Standing order " + id + " not found"));
        if (order.isCancelled()) {
            throw new BusinessRuleException("Standing order " + id + " is cancelled");
        }
        refuseOtherPaths(operations);
        JsonNode current = jsonMapper.valueToTree(PaymentDetails.from(order));
        PaymentDetails patched = readPayment(JsonPatch.apply(operations, current));
        validate(patched);

        // No save(): the order is managed, so Hibernate writes the changes when the transaction commits.
        // Two decimals and no blank description, as in create
        order.setAmount(patched.amount().setScale(2));
        order.setDescription(StringUtils.hasText(patched.description()) ? patched.description().strip() : null);
    }

    // @EventListener: Spring calls this when an AccountClosed is published. It is synchronous, so it runs
    // inside the transaction that closes the account (course page 24): both commit or neither does. Only the
    // orders that pay from the account are cancelled; the query skips those already cancelled, so they keep
    // their date. An order paying into it may come from any bank and is left alone
    @EventListener
    public void cancelOrdersOfClosedAccount(AccountClosed event) {
        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        standingOrderRepository.findByAccountIdAndCancelledAtIsNullOrderByIdAsc(event.accountId())
                .forEach(order -> order.setCancelledAt(now));
    }

    // The two methods below are for StandingOrderJob only. No @PreAuthorize: the job runs on the scheduler's
    // thread with no logged-in user, and no controller calls them

    // The active orders whose day has come, oldest first
    @Transactional(readOnly = true)
    public List<DuePayment> findDue(LocalDate today) {
        return standingOrderRepository.findByCancelledAtIsNullAndNextRunOnLessThanEqualOrderByIdAsc(today).stream()
                .map(DuePayment::from)
                .toList();
    }

    // Writes how the run went and moves the order one month on, keeping its day. A failed payment is not
    // retried: it waits for the next month, as the spec says
    @Transactional
    public void recordRun(Long orderId, LocalDate runOn, RunStatus status) {
        StandingOrder order = standingOrderRepository.findById(orderId)
                .orElseThrow(() -> new ResourceNotFoundException("Standing order " + orderId + " not found"));
        order.setLastRunOn(runOn);
        order.setLastStatus(status);
        order.setNextRunOn(runOn.plusMonths(1).withDayOfMonth(order.getDayOfMonth()));
    }

    // Checked before anything is applied, so the whole patch is refused (422). A missing operation or a path that is
    // not a JSON Pointer is left to JsonPatch, which answers 400 for it
    private static void refuseOtherPaths(List<JsonPatchOperation> operations) {
        Map<String, String> errors = new TreeMap<>();
        for (JsonPatchOperation operation : operations) {
            if (operation != null && operation.path() != null && operation.path().startsWith("/")
                    && !PAYMENT_PATHS.contains(operation.path())) {
                errors.put(operation.path(), "Only /amount and /description can be patched");
            }
        }
        if (!errors.isEmpty()) {
            throw new InvalidPatchException("The patch touches data that cannot be changed", errors);
        }
    }

    // The kind of each value is checked on the JSON first: Jackson would read "12.50" in quotes as a number by
    // itself. A null or removed amount is left to the validation (required)
    private PaymentDetails readPayment(JsonNode patched) {
        Map<String, String> errors = new TreeMap<>();
        JsonNode amount = patched.get("amount");
        if (amount != null && !amount.isNull() && !amount.isNumber()) {
            errors.put("amount", "Must be a number");
        }
        JsonNode description = patched.get("description");
        if (description != null && !description.isNull() && !description.isString()) {
            errors.put("description", "Must be text");
        }
        if (!errors.isEmpty()) {
            throw new InvalidPatchException("The patch gives a field a value of the wrong type", errors);
        }
        return jsonMapper.treeToValue(patched, PaymentDetails.class);
    }

    // The rules of PaymentDetails on the patched data: a broken one refuses the patch with 422 and the same errors
    // map a 400 has
    private void validate(PaymentDetails payment) {
        Map<String, String> errors = new TreeMap<>();
        validator.validate(payment).forEach(violation -> errors.merge(
                violation.getPropertyPath().toString(), violation.getMessage(), (first, second) -> first + "; " + second));
        if (!errors.isEmpty()) {
            throw new InvalidPatchException("The patch would leave the payment invalid", errors);
        }
    }

    // The first date on or after today whose day is dayOfMonth: today itself when the day matches.
    // dayOfMonth is at most 28, so withDayOfMonth never fails
    static LocalDate firstRunOn(int dayOfMonth, LocalDate today) {
        return today.getDayOfMonth() <= dayOfMonth
                ? today.withDayOfMonth(dayOfMonth)
                : today.plusMonths(1).withDayOfMonth(dayOfMonth);
    }
}
