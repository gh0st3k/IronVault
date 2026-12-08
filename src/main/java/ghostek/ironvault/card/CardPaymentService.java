package ghostek.ironvault.card;

import ghostek.ironvault.card.dto.CardPaymentFeed;
import ghostek.ironvault.card.dto.CardPaymentRequest;
import ghostek.ironvault.card.dto.CardPaymentResponse;
import ghostek.ironvault.card.dto.DailyLimitResponse;
import ghostek.ironvault.common.exception.BusinessRuleException;
import ghostek.ironvault.common.exception.ResourceNotFoundException;
import ghostek.ironvault.transaction.TransactionService;
import ghostek.ironvault.transaction.dto.MovementRequest;
import ghostek.ironvault.transaction.dto.TransactionResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Limit;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;

@Service
@RequiredArgsConstructor
public class CardPaymentService {

    private final CardRepository cardRepository;
    private final CardPaymentRepository cardPaymentRepository;
    // The money moves through the ledger's service, never its repository
    private final TransactionService transactionService;

    // Paying moves money, so only the owner, as every movement: an admin gets 403. One transaction from the checks
    // to the payment row: if the movement fails (no money, frozen account) nothing is written.
    // The card is read FOR NO KEY UPDATE before any check (#425). @Version on the account is not enough: a second
    // payment could add up today's payments before the first commits and read the account after it, see no
    // conflict and pass the limit too. With the lock it waits for the first and then counts it
    @Transactional
    @PreAuthorize("@cardAccess.isOwner(#id, authentication)")
    public CardPaymentResponse pay(Long id, CardPaymentRequest request) {
        Card card = cardRepository.findByIdForUpdate(id)
                .orElseThrow(() -> new ResourceNotFoundException("Card " + id + " not found"));
        BigDecimal amount = request.amount().setScale(2);
        if (card.getStatus() != CardStatus.ACTIVE) {
            throw new BusinessRuleException("Card " + id + " is " + card.getStatus() + " and cannot pay");
        }
        // The expiry date is the last valid day. The nightly job cancels expired cards, so until it runs a card can
        // be expired and still ACTIVE: today in UTC, the clock the job and issue use
        LocalDate today = LocalDate.now(ZoneOffset.UTC);
        if (card.getExpiryDate().isBefore(today)) {
            throw new BusinessRuleException("Card " + id + " has expired");
        }
        // What it paid since the start of today, plus this one, must not pass the limit; exactly the limit is fine
        BigDecimal left = dailyLimit(card, today).left();
        if (amount.compareTo(left) > 0) {
            throw new BusinessRuleException("Card " + id + " has " + left
                    + " left of its daily limit of " + card.getDailyLimit() + " today");
        }

        // The merchant is the description of the movement; the card number goes nowhere
        TransactionResponse movement = transactionService.payWithCard(card.getAccount().getIban(),
                new MovementRequest(amount, request.merchant().strip()));

        CardPayment payment = new CardPayment();
        payment.setCard(card);
        payment.setTransactionId(movement.id());
        payment.setAmount(amount);
        payment.setMerchant(request.merchant().strip());
        return CardPaymentResponse.from(cardPaymentRepository.save(payment));
    }

    // The owner or an admin, as reading the card. A payment that does not exist or belongs to another card is 404
    @Transactional(readOnly = true)
    @PreAuthorize("hasRole('ADMIN') or @cardAccess.isOwner(#id, authentication)")
    public CardPaymentResponse getById(Long id, Long paymentId) {
        return cardPaymentRepository.findByIdAndCardId(paymentId, id)
                .map(CardPaymentResponse::from)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Payment " + paymentId + " of card " + id + " not found"));
    }

    // The payments of a card, newest first whatever sort the client sends; an empty page when there is none. The
    // rule of reading one payment. A cancelled or expired card keeps its list: the payments were made. The card is
    // looked up first so an admin gets 404 for an id that does not exist (a customer already got 403)
    @Transactional(readOnly = true)
    @PreAuthorize("hasRole('ADMIN') or @cardAccess.isOwner(#id, authentication)")
    public Page<CardPaymentResponse> list(Long id, Pageable pageable) {
        findCard(id);
        Pageable newestFirst = PageRequest.of(pageable.getPageNumber(), pageable.getPageSize(),
                Sort.by(Sort.Direction.DESC, "id"));
        return cardPaymentRepository.findByCardId(id, newestFirst).map(CardPaymentResponse::from);
    }

    // Cursor feed (course page 13), as the audit log has: newest first, then older than the cursor. A page number
    // moves when new payments arrive at the top; "older than this id" does not. One extra payment is read to know
    // whether there is a next page, so no count query runs and nextCursor is null exactly on the last one. The rule
    // of the list, with the card looked up first for the same 404
    @Transactional(readOnly = true)
    @PreAuthorize("hasRole('ADMIN') or @cardAccess.isOwner(#id, authentication)")
    public CardPaymentFeed feed(Long id, Long cursor, int limit) {
        findCard(id);
        List<CardPayment> rows = cursor == null
                ? cardPaymentRepository.findByCardIdOrderByIdDesc(id, Limit.of(limit + 1))
                : cardPaymentRepository.findByCardIdAndIdLessThanOrderByIdDesc(id, cursor, Limit.of(limit + 1));

        boolean more = rows.size() > limit;
        List<CardPayment> page = more ? rows.subList(0, limit) : rows;
        Long nextCursor = more ? page.getLast().getId() : null;
        return new CardPaymentFeed(page.stream().map(CardPaymentResponse::from).toList(), nextCursor);
    }

    private Card findCard(Long id) {
        return cardRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Card " + id + " not found"));
    }

    // What a card can still pay today, the same numbers pay checks. Any status answers: a blocked, cancelled or
    // expired card cannot pay, but what it paid is still true. The card is looked up first, so an admin gets 404
    // for an id that does not exist (a customer already got 403)
    @Transactional(readOnly = true)
    @PreAuthorize("hasRole('ADMIN') or @cardAccess.isOwner(#id, authentication)")
    public DailyLimitResponse getDailyLimit(Long id) {
        return dailyLimit(findCard(id), LocalDate.now(ZoneOffset.UTC));
    }

    // The one place that says what is left of a limit on a day: what the card paid since the start of that day in
    // UTC, taken from its limit. Never below 0.00: the limit can be lowered under what was already paid
    private DailyLimitResponse dailyLimit(Card card, LocalDate day) {
        OffsetDateTime startOfDay = day.atStartOfDay().atOffset(ZoneOffset.UTC);
        BigDecimal paid = cardPaymentRepository.sumPaidSince(card.getId(), startOfDay).setScale(2);
        BigDecimal limit = card.getDailyLimit().setScale(2);
        BigDecimal left = limit.subtract(paid).max(BigDecimal.ZERO).setScale(2);
        return new DailyLimitResponse(card.getId(), limit, paid, left, card.getAccount().getCurrency(), day);
    }
}
