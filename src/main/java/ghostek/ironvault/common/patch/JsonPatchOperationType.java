package ghostek.ironvault.common.patch;

import com.fasterxml.jackson.annotation.JsonProperty;

// The RFC 6902 operations IronVault supports. copy and move are left out: no endpoint needs them.
// JSON writes the names in lowercase, so each constant says its JSON name
// (Jackson 3 still reads the annotations from the com.fasterxml package)
public enum JsonPatchOperationType {
    @JsonProperty("add") ADD,
    @JsonProperty("remove") REMOVE,
    @JsonProperty("replace") REPLACE,
    @JsonProperty("test") TEST
}
