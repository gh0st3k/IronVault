package ghostek.ironvault.statement;

// A statement as a CSV file: the name the client saves it under and its text. The controller needs both, and the
// name reads the LAZY account, so the service builds it inside its transaction
public record StatementCsv(String filename, String content) {
}
