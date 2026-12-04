package ghostek.ironvault.transaction;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

// Deposits, withdrawals and transfers will write their movements to the ledger through this service
@Service
@RequiredArgsConstructor
public class TransactionService {

    private final TransactionRepository transactionRepository;
}
