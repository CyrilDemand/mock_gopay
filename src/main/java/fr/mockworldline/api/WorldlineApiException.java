package fr.mockworldline.api;

import java.util.List;

import fr.mockworldline.api.dto.WorldlineModels.APIError;

/**
 * Erreur renvoyée au format Worldline : {@code {"errorId": "...", "errors": [...]}}, plus un éventuel
 * {@code refundResult} / {@code paymentResult} (le SDK lève alors DeclinedRefundException / DeclinedPaymentException).
 */
public class WorldlineApiException extends RuntimeException {

    private final int httpStatus;
    private final List<APIError> errors;
    private final Object refundResult;

    public WorldlineApiException(int httpStatus, List<APIError> errors, Object refundResult) {
        super(errors.isEmpty() ? "HTTP " + httpStatus : errors.getFirst().message());
        this.httpStatus = httpStatus;
        this.errors = errors;
        this.refundResult = refundResult;
    }

    public WorldlineApiException(int httpStatus, APIError error) {
        this(httpStatus, List.of(error), null);
    }

    public int getHttpStatus() { return httpStatus; }
    public List<APIError> getErrors() { return errors; }
    public Object getRefundResult() { return refundResult; }
}
