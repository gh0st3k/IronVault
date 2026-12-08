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
            "9999999999, ES9199990001409999999999",
            "85, ES9799990001410000000085",           // highest check digits the standard allows
            "259, ES9899990001450000000259",
            "46, ES0299990001470000000046"            // lowest check digits the standard allows
    })
    void givenAccountNumber_whenGenerated_thenIbanHasTheRightDigits(long accountNumber, String expected) {
        assertEquals(expected, Iban.generate(accountNumber));
    }

    // Account numbers come from a sequence that starts at 1, so 1 is the smallest and 0 is out of range (#351)
    @Test
    void givenSmallestAccountNumber_whenGenerated_thenItIsPaddedToTenDigits() {
        String iban = Iban.generate(1);

        assertEquals(24, iban.length());
        assertEquals("0000000001", iban.substring(14));
    }

    @ParameterizedTest
    @ValueSource(longs = {-1, 0, 10_000_000_000L})
    void givenNumberOutOfRange_whenGenerated_thenThrows(long accountNumber) {
        assertThrowsExactly(IllegalArgumentException.class, () -> Iban.generate(accountNumber));
    }

    @ParameterizedTest
    @ValueSource(longs = {1, 7, 42, 46, 85, 259, 999, 1234567890L, 9999999999L})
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
            "ES91210004184502000513A2",     // letter inside the number
            "ES0099990001410000000085",     // 00 is 97 modulo 97, but check digits go from 02 to 98
            "ES0199990001450000000259",     // 01 is 98 modulo 97
            "ES9999990001470000000046"      // 99 is 02 modulo 97
    })
    void givenWrongIban_whenValidated_thenItIsNotValid(String iban) {
        assertFalse(Iban.isValid(iban));
    }

    @Test
    void givenSpacesAndLowercase_whenNormalized_thenBothAreFixed() {
        assertEquals("ES9121000418450200051332", Iban.normalize("es91 2100 0418 4502 0005 1332"));
    }

    @Test
    void givenTabsAndNewlines_whenNormalized_thenTheyAreRemoved() {
        String normalized = Iban.normalize("es91\t2100\n0418 4502 0005 1332");

        assertEquals("ES9121000418450200051332", normalized);
        assertTrue(Iban.isValid(normalized));
    }

    @Test
    void givenNull_whenNormalized_thenStaysNull() {
        assertNull(Iban.normalize(null));
    }
}
