package ghostek.ironvault.transaction.dto;

import io.swagger.v3.oas.annotations.media.Schema;

import java.util.List;

// The cursor page of course page 13, exactly its shape: {"data": [...], "nextCursor": ...}. nextCursor is the
// id of the last movement in data, or null when there is nothing older
@Schema(description = "A page of movements for infinite scrolling")
public record TransactionFeed(
        @Schema(description = "Movements, newest first")
        List<TransactionResponse> data,
        @Schema(description = "Send it as cursor to get the next page, null when there is nothing older", example = "101")
        Long nextCursor) {
}
