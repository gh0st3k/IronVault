package ghostek.ironvault.common.patch;

import org.junit.jupiter.api.Test;
import tools.jackson.core.JacksonException;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

// Plain JUnit: the patch utility is pure logic on JSON trees, no Spring needed
class JsonPatchTest {

    private final JsonMapper mapper = new JsonMapper();

    @Test
    void read_patchDocument_mapsEachOperation() {
        List<JsonPatchOperation> operations = read("""
                [
                  {"op": "replace", "path": "/email", "value": "ana@example.com"},
                  {"op": "remove", "path": "/secondSurname"}
                ]
                """);

        assertEquals(JsonPatchOperationType.REPLACE, operations.get(0).op());
        assertEquals("/email", operations.get(0).path());
        assertEquals("ana@example.com", operations.get(0).value().asString());
        assertEquals(JsonPatchOperationType.REMOVE, operations.get(1).op());
        assertNull(operations.get(1).value());
    }

    // copy and move are not supported, so Jackson refuses them while reading the body (a 400 in a controller)
    @Test
    void read_unsupportedOperation_fails() {
        assertThrows(JacksonException.class, () -> read("""
                [{"op": "move", "from": "/email", "path": "/phone"}]
                """));
    }

    private List<JsonPatchOperation> read(String json) {
        return mapper.readValue(json, new TypeReference<>() {});
    }
}
