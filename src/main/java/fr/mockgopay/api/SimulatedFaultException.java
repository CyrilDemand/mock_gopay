package fr.mockgopay.api;

import fr.mockgopay.domain.ApiOperation;

/** Panne injectée volontairement (paramètres > pannes). */
public class SimulatedFaultException extends RuntimeException {

    private final int httpStatus;
    private final ApiOperation operation;
    private final boolean executed;

    public SimulatedFaultException(ApiOperation operation, int httpStatus, boolean executed) {
        super("Panne simulée sur " + operation + (executed ? " (opération exécutée)" : " (opération non exécutée)"));
        this.operation = operation;
        this.httpStatus = httpStatus;
        this.executed = executed;
    }

    public int getHttpStatus() { return httpStatus; }
    public ApiOperation getOperation() { return operation; }
    public boolean isExecuted() { return executed; }
}
