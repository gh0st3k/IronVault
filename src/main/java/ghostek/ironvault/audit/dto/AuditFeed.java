package ghostek.ironvault.audit.dto;

import io.swagger.v3.oas.annotations.media.Schema;

import java.util.List;

// The shape of a cursor page in the course: the lines and the cursor that asks for the older ones
@Schema(description = "A page of the audit log read with a cursor")
public record AuditFeed(
        @Schema(description = "Lines, newest first")
        List<AuditEntryResponse> data,
        @Schema(description = "Send it as cursor to get the next page, null when there is nothing older", example = "101")
        Long nextCursor) {
}
