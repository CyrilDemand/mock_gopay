package fr.mockgopay.api;

import java.util.List;

import org.springframework.http.HttpStatus;

/** Erreur métier renvoyée au format GoPay ({"date_issued":..., "errors":[...]}). */
public class GopayApiException extends RuntimeException {

    /** Une erreur élémentaire. field == null pour une erreur globale (scope G). */
    public record Item(GopayErrorCode code, String field, String description) {
    }

    private final HttpStatus status;
    private final List<Item> items;

    public GopayApiException(HttpStatus status, List<Item> items) {
        super(items.stream().map(i -> i.code().name() + (i.field() != null ? " [" + i.field() + "]" : "")
                + " : " + i.description()).reduce((a, b) -> a + " ; " + b).orElse("erreur"));
        this.status = status;
        this.items = List.copyOf(items);
    }

    public GopayApiException(HttpStatus status, GopayErrorCode code, String field, String description) {
        this(status, List.of(new Item(code, field, description)));
    }

    /** Erreur de validation ou d'état : HTTP 409, comme l'API GoPay. */
    public static GopayApiException validation(GopayErrorCode code, String field, String description) {
        return new GopayApiException(HttpStatus.CONFLICT, code, field, description);
    }

    public static GopayApiException notFound(long id) {
        return new GopayApiException(HttpStatus.NOT_FOUND, GopayErrorCode.PAYMENT_NOT_FOUND, null,
                "Aucun paiement avec l'id " + id);
    }

    public static GopayApiException unauthorized(GopayErrorCode code, String description) {
        return new GopayApiException(HttpStatus.FORBIDDEN, code, null, description);
    }

    public HttpStatus getStatus() { return status; }
    public List<Item> getItems() { return items; }
}
