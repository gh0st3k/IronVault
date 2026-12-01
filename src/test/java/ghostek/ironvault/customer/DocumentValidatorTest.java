package ghostek.ironvault.customer;

import ghostek.ironvault.common.exception.InvalidInputException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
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

    // The messages are checked too: they show which rule rejected the document, not only that one did
    @ParameterizedTest
    @ValueSource(strings = {"XX", "ESP", "es"})
    void validate_countryNotInIso3166_throws(String country) {
        InvalidInputException e = assertThrows(InvalidInputException.class,
                () -> DocumentValidator.validate(DocumentType.PASSPORT, country, "PA1234567"));
        assertEquals("Unknown country code: " + country, e.getMessage());
    }

    @ParameterizedTest
    @CsvSource({"DNI, 12345678Z, PT", "NIE, X1234567L, FR"})
    void validate_spanishDocumentFromAnotherCountry_throws(DocumentType type, String number, String country) {
        InvalidInputException e = assertThrows(InvalidInputException.class,
                () -> DocumentValidator.validate(type, country, number));
        assertEquals(type + " documents must be issued in ES", e.getMessage());
    }

    @Test
    void validate_spanishPassport_passes() {
        assertDoesNotThrow(() -> DocumentValidator.validate(DocumentType.PASSPORT, "ES", "PA1234567"));
    }

    // @Valid should stop these before the service, but the validator must not fail with a NullPointerException
    @ParameterizedTest
    @CsvSource({", ES, 12345678Z", "DNI, , 12345678Z", "DNI, ES, "})
    void validate_missingValue_throws(DocumentType type, String country, String number) {
        InvalidInputException e = assertThrows(InvalidInputException.class,
                () -> DocumentValidator.validate(type, country, number));
        assertEquals("Document type, country and number are required", e.getMessage());
    }

    // Clients type documents the way they read them on the card: lowercase, with spaces or hyphens
    @Test
    void normalize_removesSpacesAndHyphensAndUppercases() {
        assertEquals("12345678Z", DocumentValidator.normalize("12345678-z"));
        assertEquals("X1234567L", DocumentValidator.normalize(" x 1234567 l "));
        assertEquals("PA1234567", DocumentValidator.normalize("pa\t1234\n567"));
    }

    @Test
    void normalize_null_staysNull() {
        assertNull(DocumentValidator.normalize(null));
    }
}
