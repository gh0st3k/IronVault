package ghostek.ironvault.customer;

import ghostek.ironvault.common.exception.InvalidInputException;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;

// Plain JUnit: the validator is pure logic, so no Spring context and no database
class DocumentValidatorTest {

    @ParameterizedTest
    @ValueSource(strings = {"12345678Z", "00000000T"})
    void validate_dniWithRightLetter_passes(String number) {
        assertDoesNotThrow(() -> DocumentValidator.validate(DocumentType.DNI, "ES", number));
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "12345678A",    // right shape, wrong check letter
            "1234567Z",     // 7 digits
            "123456789Z",   // 9 digits
            "12345678",     // no letter
            "X1234567L"     // a valid NIE is still not a DNI
    })
    void validate_wrongDni_throws(String number) {
        assertThrows(InvalidInputException.class,
                () -> DocumentValidator.validate(DocumentType.DNI, "ES", number));
    }

    // Same digits with each prefix: X, Y and Z count as 0, 1 and 2, so each one needs a different letter
    @ParameterizedTest
    @ValueSource(strings = {"X1234567L", "Y1234567X", "Z1234567R"})
    void validate_nieWithRightLetterForItsPrefix_passes(String number) {
        assertDoesNotThrow(() -> DocumentValidator.validate(DocumentType.NIE, "ES", number));
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "X1234567X",    // the letter of Y1234567
            "Z1234567L",    // the letter of X1234567
            "W1234567L",    // W is not a NIE prefix
            "X123456L",     // 6 digits
            "12345678Z"     // a valid DNI is still not a NIE
    })
    void validate_wrongNie_throws(String number) {
        assertThrows(InvalidInputException.class,
                () -> DocumentValidator.validate(DocumentType.NIE, "ES", number));
    }

    // Passports have no check digit we can compute, only the length and the characters are checked
    @ParameterizedTest
    @ValueSource(strings = {"AB123", "PA1234567", "A1B2C3D4E5F6G7H8I9J0"})
    void validate_passportFrom5To20LettersAndDigits_passes(String number) {
        assertDoesNotThrow(() -> DocumentValidator.validate(DocumentType.PASSPORT, "US", number));
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "AB12",                     // 4 characters
            "A1B2C3D4E5F6G7H8I9J0K",    // 21 characters
            "PA.123456",                // symbol
            "pa1234567"                 // lowercase: the service normalizes before validating
    })
    void validate_wrongPassport_throws(String number) {
        assertThrows(InvalidInputException.class,
                () -> DocumentValidator.validate(DocumentType.PASSPORT, "US", number));
    }
}
