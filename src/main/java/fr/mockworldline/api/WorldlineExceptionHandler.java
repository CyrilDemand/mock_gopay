package fr.mockworldline.api;

import java.util.List;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.servlet.resource.NoResourceFoundException;

import fr.mockworldline.api.dto.WorldlineModels.APIError;
import fr.mockworldline.api.dto.WorldlineModels.ErrorResponse;
import jakarta.servlet.http.HttpServletRequest;
import tools.jackson.databind.ObjectMapper;

/** Erreurs de l'API /v2 au format Worldline ({@code errorId} + {@code errors[]}). */
@RestControllerAdvice(basePackageClasses = WorldlineExceptionHandler.class)
public class WorldlineExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(WorldlineExceptionHandler.class);

    private final ObjectMapper json;

    public WorldlineExceptionHandler(ObjectMapper json) {
        this.json = json;
    }

    private static ResponseEntity<ErrorResponse> body(WorldlineApiException e) {
        return ResponseEntity.status(e.getHttpStatus()).contentType(MediaType.APPLICATION_JSON)
                .body(new ErrorResponse(UUID.randomUUID().toString(), e.getErrors(), e.getRefundResult()));
    }

    @ExceptionHandler(WorldlineApiException.class)
    public ResponseEntity<ErrorResponse> worldline(WorldlineApiException e) {
        return body(e);
    }

    @ExceptionHandler(SimulatedFaultException.class)
    public ResponseEntity<ErrorResponse> fault(SimulatedFaultException e, HttpServletRequest request) {
        if (e.isAfterProcessing() && e.getRealResult() instanceof ResponseEntity<?> real) {
            // la réponse réelle est conservée pour un rejeu avec la même clé d'idempotence
            request.setAttribute(WorldlineApiFilter.REAL_STATUS, real.getStatusCode().value());
            request.setAttribute(WorldlineApiFilter.REAL_BODY, real.getBody() == null ? null : json.writeValueAsString(real.getBody()));
        }
        return body(Errors.simulatedFault(e.getHttpStatus(), e.getOperation().getLabel(), e.isAfterProcessing()));
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<ErrorResponse> unreadable(HttpMessageNotReadableException e) {
        String msg = e.getMostSpecificCause().getMessage();
        return body(Errors.badJson(msg == null ? "?" : msg.lines().findFirst().orElse(msg)));
    }

    @ExceptionHandler(ObjectOptimisticLockingFailureException.class)
    public ResponseEntity<ErrorResponse> conflict(ObjectOptimisticLockingFailureException e) {
        return body(new WorldlineApiException(409, List.of(new APIError("50001129", "PAYMENT_PLATFORM_ERROR", "50001129", 409,
                "CONCURRENT_UPDATE", "Le paiement a été modifié en même temps par une autre opération : réessayez", null, true)), null));
    }

    @ExceptionHandler(NoResourceFoundException.class)
    public ResponseEntity<ErrorResponse> notFound(NoResourceFoundException e, HttpServletRequest request) {
        return body(Errors.notSimulated(request.getMethod(), request.getRequestURI()));
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ErrorResponse> other(Exception e) {
        log.error("Erreur interne du mock", e);
        return body(new WorldlineApiException(500, List.of(new APIError("9999", "DIRECT_PLATFORM_ERROR", "9999", 500,
                "INTERNAL_SERVER_ERROR", "Erreur interne du mock : " + e, null, true)), null));
    }
}
