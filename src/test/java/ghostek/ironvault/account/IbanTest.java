package ghostek.ironvault.account;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrowsExactly;
import static org.junit.jupiter.api.Assertions.assertTrue;

class IbanTest {

    @ParameterizedTest
    @CsvSource({
            "1, ES8099990001450000000001",
            "42, ES8399990001490000000042",
            "1000000000, ES1999990001411000000000",   // the control digit comes out as 10 and becomes 1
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
        assertThrowsExactly(IllegalArgumentException.class, () -> Iban.generate(accountNumber));
    }

    @ParameterizedTest
    @ValueSource(longs = {0, 1, 7, 42, 999, 1234567890L, 9999999999L})
    void givenGeneratedIban_whenValidated_thenItIsValid(long accountNumber) {
        assertTrue(Iban.isValid(Iban.generate(accountNumber)));
    }

    @ParameterizedTest
    @ValueSource(strings = {"ES9121000418450200051332", "es91 2100 0418 4502 0005 1332"})
    void givenKnownIban_whenValidated_thenItIsValid(String iban) {
        assertTrue(Iban.isValid(iban));
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {
            "",
            "   ",
            "ES9121000418450200051333",     // last digit changed
            "ES9221000418450200051332",     // only the mod-97 check digits are wrong (91 -> 92)
            "ES4299990001550000000001",     // right mod-97, wrong first control digit (4 -> 5)
            "FR1420041010050500013M02606",  // French
            "ES912100041845020005133",      // 23 characters
            "ES91210004184502000513320",    // 25 characters
            "ES91210004184502000513A2"      // letter inside the number
    })
    void givenWrongIban_whenValidated_thenItIsNotValid(String iban) {
        assertFalse(Iban.isValid(iban));
    }

    @Test
    void givenSpacesAndLowercase_whenNormalized_thenBothAreFixed() {
        assertEquals("ES9121000418450200051332", Iban.normalize("es91 2100 0418 4502 0005 1332"));
    }

    @Test
    void givenNull_whenNormalized_thenStaysNull() {
        assertNull(Iban.normalize(null));
    }
}
