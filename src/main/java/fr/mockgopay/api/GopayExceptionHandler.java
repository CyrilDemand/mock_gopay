package fr.mockgopay.api;

import java.time.OffsetDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

import fr.mockgopay.api.dto.GopayModels.GopayError;
import fr.mockgopay.api.dto.GopayModels.GopayErrorResponse;

/** Traduit les erreurs de l'API compatible GoPay au format d'erreur GoPay. */
@RestControllerAdvice(basePackages = {"fr.mockgopay.api", "fr.mockgopay.mockapi"})
public class GopayExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GopayExceptionHandler.class);
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss.SSSZ");

    public static GopayErrorResponse body(List<GopayApiException.Item> items) {
        return new GopayErrorResponse(OffsetDateTime.now().format(DATE), items.stream()
                .map(i -> new GopayError(i.field() == null ? "G" : "F", i.field(), i.code().getCode(),
                        i.code().name(), i.code().getLabel(), i.description()))
                .toList());
    }

    private static ResponseEntity<GopayErrorResponse> respond(HttpStatus status, GopayErrorCode code, String field, String description) {
        return ResponseEntity.status(status).contentType(MediaType.APPLICATION_JSON)
                .body(body(List.of(new GopayApiException.Item(code, field, description))));
    }

    @ExceptionHandler(GopayApiException.class)
    public ResponseEntity<GopayErrorResponse> handle(GopayApiException e) {
        log.info("Erreur renvoyée au client : HTTP {} {}", e.getStatus().value(), e.getMessage());
        return ResponseEntity.status(e.getStatus()).contentType(MediaType.APPLICATION_JSON).body(body(e.getItems()));
    }

    @ExceptionHandler(SimulatedFaultException.class)
    public ResponseEntity<GopayErrorResponse> handle(SimulatedFaultException e) {
        log.warn("{}", e.getMessage());
        HttpStatus status = HttpStatus.resolve(e.getHttpStatus());
        return respond(status == null ? HttpStatus.INTERNAL_SERVER_ERROR : status, GopayErrorCode.SYSTEM_ERROR, null,
                "Panne simulée par le mock (" + e.getOperation() + ")");
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<GopayErrorResponse> handle(HttpMessageNotReadableException e) {
        return respond(HttpStatus.BAD_REQUEST, GopayErrorCode.WRONG_FORMAT, null,
                "Corps JSON illisible : " + rootMessage(e));
    }

    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public ResponseEntity<GopayErrorResponse> handle(MethodArgumentTypeMismatchException e) {
        return respond(HttpStatus.CONFLICT, GopayErrorCode.WRONG_FORMAT, e.getName(), "Valeur invalide : " + e.getValue());
    }

    @ExceptionHandler(MissingServletRequestParameterException.class)
    public ResponseEntity<GopayErrorResponse> handle(MissingServletRequestParameterException e) {
        return respond(HttpStatus.CONFLICT, GopayErrorCode.MANDATORY, e.getParameterName(), "Paramètre obligatoire manquant");
    }

    @ExceptionHandler(HttpMediaTypeNotSupportedException.class)
    public ResponseEntity<GopayErrorResponse> handle(HttpMediaTypeNotSupportedException e) {
        return respond(HttpStatus.UNSUPPORTED_MEDIA_TYPE, GopayErrorCode.INVALID_REQUEST, null,
                "Content-Type non supporté : " + e.getContentType());
    }

    @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
    public ResponseEntity<GopayErrorResponse> handle(HttpRequestMethodNotSupportedException e) {
        return respond(HttpStatus.METHOD_NOT_ALLOWED, GopayErrorCode.INVALID_REQUEST, null,
                "Méthode HTTP non supportée : " + e.getMethod());
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<GopayErrorResponse> handle(Exception e) {
        log.error("Erreur inattendue", e);
        return respond(HttpStatus.INTERNAL_SERVER_ERROR, GopayErrorCode.SYSTEM_ERROR, null, rootMessage(e));
    }

    private static String rootMessage(Throwable t) {
        Throwable r = t;
        while (r.getCause() != null && r.getCause() != r) {
            r = r.getCause();
        }
        String m = r.getMessage();
        return m == null ? r.getClass().getSimpleName() : (m.length() > 300 ? m.substring(0, 300) + "…" : m);
    }
}
