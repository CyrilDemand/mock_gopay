package fr.mockworldline.api;

import fr.mockworldline.domain.ApiOperation;

/** Panne injectée. {@code realResult} : la réponse qu'aurait eue l'appel quand la panne survient APRÈS le traitement. */
public class SimulatedFaultException extends RuntimeException {

    private final ApiOperation operation;
    private final int httpStatus;
    private final boolean afterProcessing;
    private final transient Object realResult;

    public SimulatedFaultException(ApiOperation operation, int httpStatus, boolean afterProcessing, Object realResult) {
        super("Panne simulée sur " + operation);
        this.operation = operation;
        this.httpStatus = httpStatus;
        this.afterProcessing = afterProcessing;
        this.realResult = realResult;
    }

    public ApiOperation getOperation() { return operation; }
    public int getHttpStatus() { return httpStatus; }
    public boolean isAfterProcessing() { return afterProcessing; }
    public Object getRealResult() { return realResult; }
}
