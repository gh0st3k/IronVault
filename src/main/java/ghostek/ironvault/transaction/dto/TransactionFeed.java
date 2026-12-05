package ghostek.ironvault.transaction.dto;

import java.util.List;

// The cursor page of course page 13, exactly its shape: {"data": [...], "nextCursor": ...}. nextCursor is the
// id of the last movement in data, or null when there is nothing older
public record TransactionFeed(List<TransactionResponse> data, Long nextCursor) {
}
