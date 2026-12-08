package ghostek.ironvault.notification;

import ghostek.ironvault.notification.dto.TransferNotification;
import ghostek.ironvault.transaction.TransferCompleted;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

// The open streams of each customer, and what is sent on them. The customer id is stored with the emitter
// when the browser subscribes: the thread that later sends an event has no security context (page 28)
@Slf4j
@Service
public class NotificationService {

    // A few tabs or devices per customer; more would only hold connections open
    static final int MAX_STREAMS_PER_CUSTOMER = 5;

    // CopyOnWriteArrayList as in the course: sending walks the list while subscriptions come and go
    private final Map<Long, List<SseEmitter>> streams = new ConcurrentHashMap<>();

    public SseEmitter subscribe(Long customerId, Instant tokenExpiresAt) {
        // The stream lives as long as the token that opened it, not forever as on page 28: the token was
        // only checked when the stream opened, so after it expires the client must reconnect with a valid one
        long lifetime = Math.max(1, Duration.between(Instant.now(), tokenExpiresAt).toMillis());
        return register(customerId, new SseEmitter(lifetime));
    }

    // Package-private: a test registers a stream whose writes fail when it says so, which a real connection
    // cannot do on demand
    SseEmitter register(Long customerId, SseEmitter emitter) {
        // compute: the cap and the add run atomically with remove() on the list that is in the map, so a
        // stream closing at the same moment can neither orphan this one nor empty the list under the cap
        List<SseEmitter> evicted = new ArrayList<>();
        streams.compute(customerId, (id, own) -> {
            List<SseEmitter> list = own == null ? new CopyOnWriteArrayList<>() : own;
            while (list.size() >= MAX_STREAMS_PER_CUSTOMER) {
                evicted.add(list.removeFirst());
            }
            list.add(emitter);
            return list;
        });
        // Completed outside compute: completing runs callbacks that call remove() on the same map
        evicted.forEach(this::completeQuietly);

        emitter.onCompletion(() -> remove(customerId, emitter));
        // Completing on timeout ends the stream cleanly; otherwise Spring would try to write an error response
        // on a stream that already started
        emitter.onTimeout(() -> {
            remove(customerId, emitter);
            emitter.complete();
        });
        emitter.onError(error -> remove(customerId, emitter));

        // The first event tells the client the stream is open, and sends the response headers at once
        send(customerId, emitter, () -> SseEmitter.event().name("connected").data(Map.of()));
        return emitter;
    }

    // AFTER_COMMIT (page 24): only a transfer that really happened is announced; a rolled-back one never
    // reaches this method
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onTransferCompleted(TransferCompleted event) {
        TransferNotification notification = TransferNotification.from(event);
        sendToCustomer(event.fromCustomerId(), () -> SseEmitter.event().name("transfer-sent").data(notification));
        sendToCustomer(event.toCustomerId(), () -> SseEmitter.event().name("transfer-received").data(notification));
    }

    // A comment line every 20 seconds: proxies do not close a quiet connection, and a client that left is
    // found because the write fails
    @Scheduled(fixedRate = 20, timeUnit = TimeUnit.SECONDS)
    public void heartbeat() {
        streams.forEach((customerId, own) -> own.forEach(emitter ->
                send(customerId, emitter, () -> SseEmitter.event().comment("heartbeat"))));
    }

    private void sendToCustomer(Long customerId, Supplier<SseEmitter.SseEventBuilder> event) {
        streams.getOrDefault(customerId, List.of()).forEach(emitter -> send(customerId, emitter, event));
    }

    // A new builder for every emitter: a builder adds its closing line each time it is built. Any failure
    // only drops that stream: an exception here would skip the other customer's event, and Spring would only
    // log it, since AFTER_COMMIT listeners run once the transaction has completed
    private void send(Long customerId, SseEmitter emitter, Supplier<SseEmitter.SseEventBuilder> event) {
        try {
            emitter.send(event.get());
        } catch (IOException | RuntimeException gone) {
            log.debug("Dropping a notification stream of customer {}: {}", customerId, gone.getMessage());
            remove(customerId, emitter);
            completeQuietly(emitter);
        }
    }

    // After a failed write the server closes the stream on its own, and completing it once more then throws
    // IllegalStateException. The stream is gone either way, so that exception says nothing new and stops here
    private void completeQuietly(SseEmitter emitter) {
        try {
            emitter.complete();
        } catch (RuntimeException alreadyClosed) {
            log.debug("A notification stream was already closed: {}", alreadyClosed.getMessage());
        }
    }

    private void remove(Long customerId, SseEmitter emitter) {
        streams.computeIfPresent(customerId, (id, own) -> {
            own.remove(emitter);
            return own.isEmpty() ? null : own;
        });
    }
}
