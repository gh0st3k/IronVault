package ghostek.ironvault.common.patch;

import tools.jackson.databind.JsonNode;

// One operation of a JSON Patch document, e.g. {"op": "replace", "path": "/email", "value": "ana@example.com"}.
// value is a JsonNode because it can be any JSON: a string, a number, an object, null
public record JsonPatchOperation(JsonPatchOperationType op, String path, JsonNode value) {
}
