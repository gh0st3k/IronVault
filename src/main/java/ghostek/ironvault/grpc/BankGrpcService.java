package ghostek.ironvault.grpc;

import ghostek.ironvault.account.AccountService;
import ghostek.ironvault.account.dto.AccountResponse;
import ghostek.ironvault.grpc.proto.Balance;
import ghostek.ironvault.grpc.proto.BankServiceGrpc;
import ghostek.ironvault.grpc.proto.GetBalanceRequest;
import io.grpc.stub.StreamObserver;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

// The bank seen by a gRPC client (course page 28, access layer 3): one more adapter in front of the same
// AccountService as REST and MCP, with no business logic of its own. Spring gRPC finds every BindableService
// bean, and the generated base class is one. The caller's token is already in the SecurityContextHolder
// (GrpcSecurityConfig), so the @PreAuthorize of getByIban decides, and the exceptions of the service become
// status codes in GrpcErrors
@Service
@RequiredArgsConstructor
class BankGrpcService extends BankServiceGrpc.BankServiceImplBase {

    private final AccountService accountService;

    @Override
    public void getBalance(GetBalanceRequest request, StreamObserver<Balance> responseObserver) {
        AccountResponse account = accountService.getByIban(request.getIban());
        Balance balance = Balance.newBuilder()
                .setIban(account.iban())
                // Protobuf has no decimal type: the amount travels as text, never as a double
                .setBalance(account.balance().setScale(2).toPlainString())
                .setCurrency(account.currency().name())
                .build();
        responseObserver.onNext(balance);
        responseObserver.onCompleted();
    }
}
