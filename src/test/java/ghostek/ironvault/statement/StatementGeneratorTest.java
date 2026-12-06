package ghostek.ironvault.statement;

import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.concurrent.CompletableFuture;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

// Plain unit test of what the job does; that it runs on another thread is tested through the API
class StatementGeneratorTest {

    private final StatementCalculator calculator = mock(StatementCalculator.class);
    private final StatementGenerator generator = new StatementGenerator(calculator, Duration.ZERO);

    @Test
    void generate_calculatorSucceeds_fillsTheStatementAndCompletes() {
        CompletableFuture<Void> done = generator.generate(7L);

        assertThat(done).isCompleted();
        verify(calculator).fill(7L);
        verify(calculator, never()).markFailed(7L);
    }

    @Test
    void generate_calculatorFails_marksTheStatementFailed() {
        doThrow(new IllegalStateException("database down")).when(calculator).fill(7L);

        CompletableFuture<Void> done = generator.generate(7L);

        assertThat(done).isCompleted();
        verify(calculator).markFailed(7L);
    }
}
