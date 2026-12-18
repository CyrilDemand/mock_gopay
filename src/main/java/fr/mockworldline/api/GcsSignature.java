package fr.mockworldline.api;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

/**
 * Signatures Worldline Direct : en-tête {@code Authorization: GCS v1HMAC:<apiKeyId>:<signature>} des requêtes
 * et {@code X-GCS-Signature} des webhooks. Même algorithme que le SDK officiel.
 */
public final class GcsSignature {

    private static final Pattern HEADER_VALUE = Pattern.compile("\r?\n[\\s&&[^\r\n]]*");

    private GcsSignature() {
    }

    public static String hmacBase64(String secret, byte[] data) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            return Base64.getEncoder().encodeToString(mac.doFinal(data));
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    public static boolean same(String a, String b) {
        return a != null && b != null && MessageDigest.isEqual(a.getBytes(StandardCharsets.UTF_8), b.getBytes(StandardCharsets.UTF_8));
    }

    /**
     * Chaîne signée : méthode, Content-Type, Date, en-têtes x-gcs* triés, ressource canonique, chacun suivi de \n.
     *
     * @param xgcsHeaders en-têtes dont le nom commence par x-gcs (noms en minuscules)
     */
    public static String dataToSign(String method, String contentType, String date, Map<String, String> xgcsHeaders,
            String rawPath, String rawQuery) {
        StringBuilder sb = new StringBuilder();
        sb.append(method.toUpperCase()).append('\n');
        sb.append(contentType == null ? "" : contentType).append('\n');
        sb.append(date == null ? "null" : date).append('\n');
        List<String> names = xgcsHeaders.keySet().stream().sorted().toList();
        for (String name : names) {
            sb.append(name).append(':').append(canonicalizeHeaderValue(xgcsHeaders.get(name))).append('\n');
        }
        sb.append(canonicalize(rawPath));
        if (rawQuery != null) {
            sb.append('?').append(canonicalize(rawQuery));
        }
        sb.append('\n');
        return sb.toString();
    }

    static String canonicalizeHeaderValue(String value) {
        return value == null ? "" : HEADER_VALUE.matcher(value).replaceAll(" ").trim();
    }

    /** Décode une fois les %XX, sauf %2F qui reste encodé. */
    static String canonicalize(String raw) {
        if (raw == null || raw.indexOf('%') < 0) {
            return raw;
        }
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] in = raw.getBytes(StandardCharsets.UTF_8);
        for (int i = 0; i < in.length; i++) {
            if (in[i] == '%' && i + 2 < in.length) {
                int hi = Character.digit(in[i + 1], 16);
                int lo = Character.digit(in[i + 2], 16);
                if (hi >= 0 && lo >= 0 && !(hi == 2 && lo == 15)) {
                    out.write(hi * 16 + lo);
                    i += 2;
                    continue;
                }
            }
            out.write(in[i]);
        }
        return out.toString(StandardCharsets.UTF_8);
    }
}
