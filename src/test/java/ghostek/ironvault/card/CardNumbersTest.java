package ghostek.ironvault.card;

import org.junit.jupiter.api.RepeatedTest;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class CardNumbersTest {

    // Random digits: repeated so a wrong check digit cannot pass by luck
    @RepeatedTest(20)
    void generate_returnsSixteenDigitsWithOurPrefixAndAValidCheckDigit() {
        String number = CardNumbers.generate();

        assertThat(number).hasSize(16).containsOnlyDigits().startsWith("999999");
        assertThat(CardNumbers.isValid(number)).isTrue();
    }

    @Test
    void isValid_knownLuhnValidNumbers_areValid() {
        assertThat(CardNumbers.isValid("4111111111111111")).isTrue();
        assertThat(CardNumbers.isValid("4539148803436467")).isTrue();
        assertThat(CardNumbers.isValid("5555555555554444")).isTrue();
    }

    @Test
    void isValid_wrongCheckDigit_isNotValid() {
        assertThat(CardNumbers.isValid("4111111111111112")).isFalse();
        assertThat(CardNumbers.isValid("4539148803436468")).isFalse();
    }

    @Test
    void isValid_notSixteenDigits_isNotValid() {
        assertThat(CardNumbers.isValid(null)).isFalse();
        assertThat(CardNumbers.isValid("")).isFalse();
        assertThat(CardNumbers.isValid("411111111111111")).isFalse();
        assertThat(CardNumbers.isValid("4111 1111 1111 1111")).isFalse();
        assertThat(CardNumbers.isValid("41111111111111a1")).isFalse();
    }

    @Test
    void mask_keepsOnlyTheLastFourDigits() {
        assertThat(CardNumbers.mask("4111111111111234")).isEqualTo("**** **** **** 1234");
    }
}
