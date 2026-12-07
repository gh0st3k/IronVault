package ghostek.ironvault.grpc;

import ghostek.ironvault.common.exception.ResourceNotFoundException;
import io.grpc.Status;
import io.grpc.StatusException;
import org.springframework.grpc.server.exception.GrpcExceptionHandler;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.stereotype.Component;

// What REST does with GlobalExceptionHandler, for gRPC: each exception becomes a gRPC status code. Spring gRPC
// calls every GrpcExceptionHandler bean when a service throws, and uses the first answer that is not null
@Component
class GrpcErrors implements GrpcExceptionHandler {

    @Override
    public StatusException handleException(Throwable exception) {
        if (exception instanceof AuthenticationException) {
            return Status.UNAUTHENTICATED.withDescription("Authentication required").asException();
        }
        // The caller is known but may not read that account: the counterpart of 403
        if (exception instanceof AccessDeniedException) {
            return Status.PERMISSION_DENIED.withDescription("Access denied").asException();
        }
        if (exception instanceof ResourceNotFoundException) {
            return Status.NOT_FOUND.withDescription(exception.getMessage()).asException();
        }
        // Anything else is our fault: no message, so no internal detail reaches the client
        return Status.INTERNAL.withDescription("Internal error").asException();
    }
}
