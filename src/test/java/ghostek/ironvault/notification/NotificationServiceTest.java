package ghostek.ironvault.notification;

import ghostek.ironvault.account.AccountCurrency;
import ghostek.ironvault.transaction.TransferCompleted;
import org.junit.jupiter.api.Test;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

// Plain unit tests, no Spring and no server: a connection that breaks at a chosen moment cannot be made with a
// real client, so the streams here are emitters that fail when the test says so
class NotificationServiceTest {

    private final NotificationService service = new NotificationService();

    // The failed stream is first in the customer's list, so the other one is only reached if the failure
    // stays inside send
    @Test
    void heartbeat_whenAStreamFailed_stillReachesTheNextOne_andForgetsTheFailedOne() {
        TestStream failed = new TestStream();
        TestStream open = new TestStream();
        service.register(1L, failed);
        service.register(1L, open);
        failed.broken = true;

        assertThatCode(service::heartbeat).doesNotThrowAnyException();
        service.heartbeat();

        assertThat(open.sent).hasSize(3);
        assertThat(open.sent.getLast()).contains(":heartbeat");
        assertThat(failed.failedWrites).isEqualTo(1);
    }

    // The sender's stream is written first. The listener runs after the commit on the thread of the transfer:
    // an exception here would answer 500 for a transfer that happened, and skip the receiver
    @Test
    void transfer_whenTheSendersStreamFailed_stillTellsTheReceiver() {
        TestStream senders = new TestStream();
        TestStream receivers = new TestStream();
        service.register(1L, senders);
        service.register(2L, receivers);
        senders.broken = true;
        TransferCompleted transfer = new TransferCompleted(15L, "ES8099990001450000000001",
                "ES8899990001440000000003", 1L, 2L, new BigDecimal("25.50"), AccountCurrency.EUR,
                OffsetDateTime.now(ZoneOffset.UTC));

        assertThatCode(() -> service.onTransferCompleted(transfer)).doesNotThrowAnyException();

        assertThat(receivers.sent).hasSize(2);
        assertThat(receivers.sent.getLast()).contains("event:transfer-received");
    }

    // A sixth stream closes the oldest one. If that one already failed, the new subscription still opens
    @Test
    void register_whenTheStreamItReplacesAlreadyFailed_stillOpensTheNewOne() {
        TestStream oldest = new TestStream();
        service.register(1L, oldest);
        for (int i = 1; i < NotificationService.MAX_STREAMS_PER_CUSTOMER; i++) {
            service.register(1L, new TestStream());
        }
        oldest.broken = true;
        TestStream sixth = new TestStream();

        assertThatCode(() -> service.register(1L, sixth)).doesNotThrowAnyException();

        assertThat(sixth.sent).hasSize(1);
        assertThat(sixth.sent.getFirst()).contains("event:connected");
    }

    // An emitter with no connection behind it. It keeps what is sent as text; once broken, a write fails like
    // a closed connection does, and complete() throws like Tomcat does after it closed the stream on its own
    private static class TestStream extends SseEmitter {

        private final List<String> sent = new ArrayList<>();
        private boolean broken;
        private int failedWrites;

        @Override
        public void send(SseEventBuilder event) throws IOException {
            if (broken) {
                failedWrites++;
                throw new IOException("Broken pipe");
            }
            sent.add(event.build().stream().map(part -> String.valueOf(part.getData())).collect(Collectors.joining()));
        }

        @Override
        public void complete() {
            if (broken) {
                throw new IllegalStateException("The AsyncContext was used after an error");
            }
            super.complete();
        }
    }
}
