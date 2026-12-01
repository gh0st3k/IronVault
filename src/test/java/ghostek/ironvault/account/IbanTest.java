package ghostek.ironvault.account;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class IbanTest {

    @ParameterizedTest
    @CsvSource({
            "1, ES8099990001450000000001",
            "42, ES8399990001490000000042",
            "9999999999, ES9199990001409999999999"
    })
    void givenAccountNumber_whenGenerated_thenIbanHasTheRightDigits(long accountNumber, String expected) {
        assertEquals(expected, Iban.generate(accountNumber));
    }

    @Test
    void givenSmallestAccountNumber_whenGenerated_thenItIsPaddedToTenDigits() {
        String iban = Iban.generate(0);

        assertEquals(24, iban.length());
        assertEquals("0000000000", iban.substring(14));
    }

    @ParameterizedTest
    @ValueSource(longs = {-1, 10_000_000_000L})
    void givenNumberOutOfRange_whenGenerated_thenThrows(long accountNumber) {
        assertThrows(IllegalArgumentException.class, () -> Iban.generate(accountNumber));
    }
}
