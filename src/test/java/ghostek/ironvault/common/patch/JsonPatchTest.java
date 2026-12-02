package ghostek.ironvault.common.patch;

import ghostek.ironvault.common.exception.InvalidInputException;
import ghostek.ironvault.common.exception.JsonPatchFailedException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.HttpStatus;
import tools.jackson.core.JacksonException;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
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

    @Test
    void replace_existingProperty_changesOnlyThatProperty() {
        JsonNode patched = JsonPatch.apply(read("""
                [{"op": "replace", "path": "/email", "value": "new@example.com"}]
                """), json("{\"email\": \"ana@example.com\", \"phone\": \"600000000\"}"));

        assertEquals(json("{\"email\": \"new@example.com\", \"phone\": \"600000000\"}"), patched);
    }

    @Test
    void replace_nestedProperty_followsThePath() {
        JsonNode patched = JsonPatch.apply(read("""
                [{"op": "replace", "path": "/address/city", "value": "Lugo"}]
                """), json("{\"address\": {\"city\": \"Santiago\"}}"));

        assertEquals("Lugo", patched.at("/address/city").asString());
    }

    // In a path "/" separates levels, so a "/" inside a name is written ~1 (RFC 6901)
    @Test
    void replace_escapedSlashInThePath_isOneProperty() {
        JsonNode patched = JsonPatch.apply(read("""
                [{"op": "replace", "path": "/a~1b", "value": 2}]
                """), json("{\"a/b\": 1}"));

        assertEquals(json("{\"a/b\": 2}"), patched);
    }

    @Test
    void apply_neverChangesTheDocumentPassedIn() {
        JsonNode original = json("{\"email\": \"ana@example.com\"}");

        JsonPatch.apply(read("""
                [{"op": "replace", "path": "/email", "value": "new@example.com"}]
                """), original);

        assertEquals(json("{\"email\": \"ana@example.com\"}"), original);
    }

    // The values are copied into the document: changing the result must never change the operations
    @Test
    void apply_laterOperationOnAnAddedObject_leavesTheOperationsAsTheyWere() {
        List<JsonPatchOperation> operations = read("""
                [
                  {"op": "add", "path": "/address", "value": {"city": "Santiago"}},
                  {"op": "replace", "path": "/address/city", "value": "Lugo"}
                ]
                """);

        JsonNode patched = JsonPatch.apply(operations, json("{}"));

        assertEquals("Lugo", patched.at("/address/city").asString());
        assertEquals(json("{\"city\": \"Santiago\"}"), operations.get(0).value());
    }

    // RFC 5789: a valid operation that does not fit the current document is a conflict
    @ParameterizedTest
    @ValueSource(strings = {"/phone", "/address/city"})
    void replace_pathThatDoesNotExist_failsWith409(String path) {
        List<JsonPatchOperation> operations =
                List.of(new JsonPatchOperation(JsonPatchOperationType.REPLACE, path, json("\"x\"")));

        JsonPatchFailedException e = assertThrows(JsonPatchFailedException.class,
                () -> JsonPatch.apply(operations, json("{\"email\": \"ana@example.com\"}")));
        assertEquals(HttpStatus.CONFLICT, e.getStatusCode());
    }

    // A malformed operation is the client's mistake: 400
    @ParameterizedTest
    @CsvSource(nullValues = "null", value = {
            "null,    /email, 'Every patch operation needs an op'",
            "REPLACE, email,  'Invalid patch path: email'",
            "REPLACE, '',     'Every patch operation needs a path to a property'",
            "REPLACE, null,   'Every patch operation needs a path to a property'"
    })
    void apply_malformedOperation_failsWith400(JsonPatchOperationType op, String path, String message) {
        List<JsonPatchOperation> operations = List.of(new JsonPatchOperation(op, path, json("\"x\"")));

        InvalidInputException e = assertThrows(InvalidInputException.class,
                () -> JsonPatch.apply(operations, json("{\"email\": \"ana@example.com\"}")));
        assertEquals(message, e.getMessage());
    }

    // RFC 6902: add on a property that exists replaces its value
    @Test
    void add_newAndExistingProperties_setsBoth() {
        JsonNode patched = JsonPatch.apply(read("""
                [
                  {"op": "add", "path": "/secondSurname", "value": "López"},
                  {"op": "add", "path": "/phone", "value": "611111111"}
                ]
                """), json("{\"phone\": \"600000000\"}"));

        assertEquals(json("{\"phone\": \"611111111\", \"secondSurname\": \"López\"}"), patched);
    }

    @Test
    void remove_existingProperty_deletesIt() {
        JsonNode patched = JsonPatch.apply(read("""
                [{"op": "remove", "path": "/secondSurname"}]
                """), json("{\"email\": \"ana@example.com\", \"secondSurname\": \"López\"}"));

        assertEquals(json("{\"email\": \"ana@example.com\"}"), patched);
    }

    @Test
    void remove_propertyThatDoesNotExist_failsWith409() {
        List<JsonPatchOperation> operations = List.of(new JsonPatchOperation(JsonPatchOperationType.REMOVE, "/phone", null));

        assertThrows(JsonPatchFailedException.class,
                () -> JsonPatch.apply(operations, json("{\"email\": \"ana@example.com\"}")));
    }

    // test lets a client say "change the email only if it is still this one"
    @Test
    void test_matchingValue_letsTheNextOperationsRun() {
        JsonNode patched = JsonPatch.apply(read("""
                [
                  {"op": "test", "path": "/email", "value": "ana@example.com"},
                  {"op": "replace", "path": "/email", "value": "new@example.com"}
                ]
                """), json("{\"email\": \"ana@example.com\"}"));

        assertEquals("new@example.com", patched.get("email").asString());
    }

    // RFC 6902, section 4.6: numbers are equal when their values are, however they are written
    @ParameterizedTest
    @ValueSource(strings = {"1", "1.0", "1.00"})
    void test_sameNumberWrittenDifferently_passes(String value) {
        List<JsonPatchOperation> operations = read("""
                [{"op": "test", "path": "/amount", "value": %s}]
                """.formatted(value));

        assertDoesNotThrow(() -> JsonPatch.apply(operations, json("{\"amount\": 1.0}")));
    }

    @ParameterizedTest
    @ValueSource(strings = {"/email", "/phone"})
    void test_differentOrMissingValue_failsWith409(String path) {
        List<JsonPatchOperation> operations = read("""
                [
                  {"op": "test", "path": "%s", "value": "someone@example.com"},
                  {"op": "replace", "path": "/email", "value": "new@example.com"}
                ]
                """.formatted(path));

        assertThrows(JsonPatchFailedException.class,
                () -> JsonPatch.apply(operations, json("{\"email\": \"ana@example.com\"}")));
    }

    // A body like [null] reads as a list with a null operation: that must be a 400, not a NullPointerException
    @Test
    void apply_nullOperation_failsWith400() {
        List<JsonPatchOperation> operations = read("[null]");

        InvalidInputException e = assertThrows(InvalidInputException.class,
                () -> JsonPatch.apply(operations, json("{}")));
        assertEquals("Every patch operation needs an op", e.getMessage());
    }

    // An explicit "value": null is a JSON null (Jackson reads it as a NullNode), not a missing value
    @Test
    void add_explicitNullValue_setsNull() {
        JsonNode patched = JsonPatch.apply(read("""
                [{"op": "add", "path": "/secondSurname", "value": null}]
                """), json("{}"));

        assertEquals(json("{\"secondSurname\": null}"), patched);
    }

    @ParameterizedTest
    @EnumSource(value = JsonPatchOperationType.class, names = {"ADD", "REPLACE", "TEST"})
    void operationWithoutValue_failsWith400(JsonPatchOperationType op) {
        List<JsonPatchOperation> operations = List.of(new JsonPatchOperation(op, "/email", null));

        InvalidInputException e = assertThrows(InvalidInputException.class,
                () -> JsonPatch.apply(operations, json("{\"email\": \"ana@example.com\"}")));
        assertEquals("The operation on /email needs a value", e.getMessage());
    }

    private List<JsonPatchOperation> read(String json) {
        return mapper.readValue(json, new TypeReference<>() {});
    }

    private JsonNode json(String json) {
        return mapper.readTree(json);
    }
}
