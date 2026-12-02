package ghostek.ironvault.common.patch;

import ghostek.ironvault.common.exception.InvalidInputException;
import ghostek.ironvault.common.exception.JsonPatchFailedException;
import tools.jackson.core.JsonPointer;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ObjectNode;

import java.util.Comparator;
import java.util.List;

// Applies JSON Patch operations (RFC 6902) to a JSON tree, like the patch utility in the teacher's example repo.
// Only properties of objects are supported: no endpoint patches arrays
public final class JsonPatch {

    // Numbers are equal when their values are, so 1 matches 1.0 (RFC 6902, section 4.6). Jackson's plain equals
    // also compares the node type (int against double), so test uses this with JsonNode.equals(comparator, node)
    private static final Comparator<JsonNode> SAME_VALUE = (a, b) -> a.isNumber() && b.isNumber()
            ? a.decimalValue().compareTo(b.decimalValue())
            : (a.equals(b) ? 0 : 1);

    private JsonPatch() {
        // Utility class: only static methods, no instances
    }

    /* Applies the operations in order to a copy and returns it. The document passed in never changes,
       so an operation that fails leaves nothing half done. */
    public static JsonNode apply(List<JsonPatchOperation> operations, JsonNode document) {
        JsonNode patched = document.deepCopy();
        for (JsonPatchOperation operation : operations) {
            applyOne(operation, patched);
        }
        return patched;
    }

    private static void applyOne(JsonPatchOperation operation, JsonNode document) {
        if (operation == null || operation.op() == null) {
            throw new InvalidInputException("Every patch operation needs an op");
        }
        JsonPointer pointer = pointerOf(operation.path());
        ObjectNode parent = parentOf(pointer, document, operation.path());
        String property = pointer.last().getMatchingProperty();

        switch (operation.op()) {
            // add creates the property, or replaces its value if it is already there (RFC 6902, section 4.1)
            case ADD -> parent.set(property, valueOf(operation));
            case REMOVE -> {
                requireProperty(parent, property, operation.path());
                parent.remove(property);
            }
            case REPLACE -> {
                requireProperty(parent, property, operation.path());
                parent.set(property, valueOf(operation));
            }
            // test changes nothing: it stops the whole patch when the value is not the expected one
            case TEST -> {
                requireProperty(parent, property, operation.path());
                if (!parent.get(property).equals(SAME_VALUE, valueOf(operation))) {
                    throw new JsonPatchFailedException("The value at " + operation.path() + " is not the expected one");
                }
            }
        }
    }

    // JsonPointer (RFC 6901) splits the path into levels and undoes the escapes: ~1 is "/" and ~0 is "~".
    // An empty path would mean the whole document, which a patch here never replaces
    private static JsonPointer pointerOf(String path) {
        if (path == null || path.isEmpty()) {
            throw new InvalidInputException("Every patch operation needs a path to a property");
        }
        try {
            return JsonPointer.compile(path);
        } catch (IllegalArgumentException e) {
            throw new InvalidInputException("Invalid patch path: " + path);
        }
    }

    // Every operation changes one property of an object, so the path without its last level must lead to one
    private static ObjectNode parentOf(JsonPointer pointer, JsonNode document, String path) {
        if (document.at(pointer.head()) instanceof ObjectNode parent) {
            return parent;
        }
        throw new JsonPatchFailedException("Nothing to patch at " + path);
    }

    private static void requireProperty(ObjectNode parent, String property, String path) {
        if (!parent.has(property)) {
            throw new JsonPatchFailedException("Nothing to patch at " + path);
        }
    }

    // A copy, so the patched document never shares a node with the operation: a later operation that changes
    // the document must not change the patch itself
    private static JsonNode valueOf(JsonPatchOperation operation) {
        if (operation.value() == null) {
            throw new InvalidInputException("The operation on " + operation.path() + " needs a value");
        }
        return operation.value().deepCopy();
    }
}
