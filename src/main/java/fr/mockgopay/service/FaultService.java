package fr.mockgopay.service;

import java.util.EnumMap;
import java.util.Map;
import java.util.function.Supplier;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import com.fasterxml.jackson.annotation.JsonProperty;

import fr.mockgopay.api.SimulatedFaultException;
import fr.mockgopay.domain.ApiOperation;
import fr.mockgopay.domain.FaultMode;
import io.swagger.v3.oas.annotations.media.Schema;

/**
 * Injection de latence et de pannes sur les opérations de l'API GoPay.
 * La latence est appliquée APRÈS l'exécution : le client peut expirer alors que l'opération a bien eu lieu.
 */
@Service
public class FaultService {

    private static final Logger log = LoggerFactory.getLogger(FaultService.class);

    @Schema(description = "Panne injectée sur une opération")
    public record Fault(
            @Schema(description = "NONE, ERROR_BEFORE (500 sans effet) ou ERROR_AFTER (500 alors que l'opération est faite)")
            FaultMode mode,
            @Schema(description = "Latence ajoutée à la réponse, en ms (appliquée après exécution)", example = "0")
            @JsonProperty("latency_ms") long latencyMs,
            @Schema(description = "Nombre d'appels concernés par l'erreur. -1 = tous, jusqu'à désactivation", example = "1")
            int remaining,
            @Schema(description = "Code HTTP de l'erreur simulée (500, 502, 503, 504)", example = "500")
            @JsonProperty("http_status") int httpStatus) {

        public static Fault none() {
            return new Fault(FaultMode.NONE, 0, 0, 500);
        }

        public boolean isActive() {
            return latencyMs > 0 || (mode != FaultMode.NONE && remaining != 0);
        }
    }

    private final Map<ApiOperation, Fault> faults = new EnumMap<>(ApiOperation.class);

    public FaultService() {
        reset();
    }

    public synchronized Map<ApiOperation, Fault> all() {
        return new EnumMap<>(faults);
    }

    public synchronized Fault get(ApiOperation op) {
        return faults.get(op);
    }

    public synchronized void set(ApiOperation op, Fault fault) {
        FaultMode mode = fault.mode() == null ? FaultMode.NONE : fault.mode();
        int status = fault.httpStatus() >= 400 && fault.httpStatus() <= 599 ? fault.httpStatus() : 500;
        faults.put(op, new Fault(mode, Math.max(0, fault.latencyMs()), fault.remaining(), status));
    }

    public synchronized void reset() {
        for (ApiOperation op : ApiOperation.values()) {
            faults.put(op, Fault.none());
        }
    }

    /** Consomme une occurrence de panne si elle est active. */
    private synchronized boolean consume(ApiOperation op) {
        Fault f = faults.get(op);
        if (f.mode() == FaultMode.NONE || f.remaining() == 0) {
            return false;
        }
        if (f.remaining() > 0) {
            faults.put(op, new Fault(f.mode(), f.latencyMs(), f.remaining() - 1, f.httpStatus()));
        }
        return true;
    }

    public <T> T execute(ApiOperation op, Supplier<T> action) {
        Fault f = get(op);
        boolean failing = consume(op);
        if (failing && f.mode() == FaultMode.ERROR_BEFORE) {
            sleep(f.latencyMs());
            throw new SimulatedFaultException(op, f.httpStatus(), false);
        }
        T result = action.get();
        if (f.latencyMs() > 0) {
            log.info("Latence simulée de {} ms sur {}", f.latencyMs(), op);
            sleep(f.latencyMs());
        }
        if (failing && f.mode() == FaultMode.ERROR_AFTER) {
            throw new SimulatedFaultException(op, f.httpStatus(), true);
        }
        return result;
    }

    private static void sleep(long ms) {
        if (ms <= 0) {
            return;
        }
        try {
            Thread.sleep(ms);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
