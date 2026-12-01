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
}
