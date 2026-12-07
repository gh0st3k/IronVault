package ghostek.ironvault.common.config;

import ghostek.ironvault.TestcontainersConfiguration;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;

// Money is never a double, also inside a JSON tree. A JSON Patch carries its values as JsonNode, and Jackson reads
// a number with decimals into a tree as a double unless it is told otherwise. From fourteen digits before the
// point on a double no longer holds the cents: 99999999999999.99 would come back as 99999999999999.98
@SpringBootTest
@Import(TestcontainersConfiguration.class)
class JsonNumbersTest {

    private static final String LARGE_AMOUNT = "99999999999999.99";

    // The mapper of the application, the one that reads every request body
    @Autowired
    private JsonMapper jsonMapper;

    @Test
    void decimalNumberInATree_keepsEveryDigit() {
        JsonNode amount = jsonMapper.readTree("{\"amount\": " + LARGE_AMOUNT + "}").get("amount");

        assertThat(amount.isBigDecimal()).isTrue();
        assertThat(amount.decimalValue()).isEqualByComparingTo(new BigDecimal(LARGE_AMOUNT));
    }

    // What a JSON Patch does with a value: the patched tree is read back into a record
    @Test
    void decimalNumberInATree_readBackIntoARecord_keepsEveryDigit() {
        JsonNode tree = jsonMapper.readTree("{\"amount\": " + LARGE_AMOUNT + "}");

        Payment payment = jsonMapper.treeToValue(tree, Payment.class);

        assertThat(payment.amount()).isEqualByComparingTo(new BigDecimal(LARGE_AMOUNT));
    }

    record Payment(BigDecimal amount) {
    }
}
