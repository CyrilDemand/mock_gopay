package fr.mockgopay;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

import org.junit.jupiter.api.Test;

import com.sun.net.httpserver.HttpServer;

import tools.jackson.databind.JsonNode;

class NotificationTest extends AbstractIntegrationTest {

    private int received(long id) {
        int n = 0;
        for (JsonNode e : echo()) {
            if (String.valueOf(id).equals(e.get("id").asString())) {
                n++;
            }
        }
        return n;
    }

    private String deliveryStatuses(long id) {
        StringBuilder sb = new StringBuilder();
        for (JsonNode d : detail(id).get("notifications")) {
            sb.append(d.get("status").asString()).append(' ');
        }
        return sb.toString().trim();
    }

    @Test
    void notificationGetAvecIdApresPaiement() {
        long id = createPayment(token(), "CMD-N1", 1000).get("id").asLong();
        payerAction(id, "PAY");
        await("notification reçue", Duration.ofSeconds(5), () -> received(id) == 1);
        JsonNode e = echo().get(0);
        assertThat(e.get("query").asString()).isEqualTo("id=" + id);
        await("DELIVERED", Duration.ofSeconds(5), () -> deliveryStatuses(id).equals("DELIVERED"));
    }

    @Test
    void modeDuplicateEnvoiePlusieursExemplaires() {
        long id = createPayment(token(), "CMD-N2", 1000, null, "DUPLICATE", null).get("id").asLong();
        payerAction(id, "PAY");
        await("3 notifications", Duration.ofSeconds(5), () -> received(id) == 3);
    }

    @Test
    void modeNoneNEnvoieRien() throws InterruptedException {
        long id = createPayment(token(), "CMD-N3", 1000, null, "NONE", null).get("id").asLong();
        payerAction(id, "PAY");
        Thread.sleep(1000);
        assertThat(received(id)).isZero();
        assertThat(deliveryStatuses(id)).isEqualTo("SKIPPED");
    }

    @Test
    void modeDelayedArriveApresLeDelai() throws InterruptedException {
        long id = createPayment(token(), "CMD-N4", 1000, null, "DELAYED", null).get("id").asLong();
        payerAction(id, "PAY");
        Thread.sleep(400);
        assertThat(received(id)).isZero();
        await("notification retardée", Duration.ofSeconds(5), () -> received(id) == 1);
    }

    @Test
    void rejeuTantQueLeMarchandNeRepondPas2xxPuisSucces() {
        put("/mock/api/settings", "{\"echo_response_status\":500}");
        long id = createPayment(token(), "CMD-N5", 1000).get("id").asLong();
        payerAction(id, "PAY");
        await("premier échec", Duration.ofSeconds(5), () -> deliveryStatuses(id).equals("RETRYING"));
        put("/mock/api/settings", "{\"echo_response_status\":200}");
        await("succès au rejeu", Duration.ofSeconds(5), () -> deliveryStatuses(id).equals("DELIVERED"));
        JsonNode d = detail(id).get("notifications").get(0);
        assertThat(d.get("attempts").asInt()).isEqualTo(2);
        assertThat(received(id)).isEqualTo(2);
    }

    @Test
    void abandonApresLeNombreMaximalDeTentatives() {
        put("/mock/api/settings", "{\"echo_response_status\":503}");
        long id = createPayment(token(), "CMD-N6", 1000).get("id").asLong();
        payerAction(id, "PAY");
        await("abandon", Duration.ofSeconds(8), () -> deliveryStatuses(id).equals("ABANDONED"));
        assertThat(detail(id).get("notifications").get(0).get("attempts").asInt()).isEqualTo(3);

        // relance manuelle
        put("/mock/api/settings", "{\"echo_response_status\":200}");
        long deliveryId = detail(id).get("notifications").get(0).get("id").asLong();
        post("/mock/api/notifications/" + deliveryId + "/retry", null);
        await("relance réussie", Duration.ofSeconds(5), () -> deliveryStatuses(id).equals("DELIVERED"));
    }

    @Test
    void uneRedirectionEstUnEchec() throws IOException {
        HttpServer server = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
        server.createContext("/notify", ex -> {
            ex.getResponseHeaders().add("Location", "/login");
            ex.sendResponseHeaders(302, -1);
            ex.close();
        });
        server.start();
        try {
            String url = "http://localhost:" + server.getAddress().getPort() + "/notify";
            put("/mock/api/settings", "{\"forced_notification_url\":\"" + url + "\"}");
            long id = createPayment(token(), "CMD-N7", 1000).get("id").asLong();
            payerAction(id, "PAY");
            await("échec sur 302", Duration.ofSeconds(5), () -> deliveryStatuses(id).startsWith("RETRYING"));
            assertThat(detail(id).get("notifications").get(0).get("last_error").asString()).contains("Redirection 302");
        } finally {
            server.stop(0);
        }
    }

    @Test
    void urlForceeRemplaceLaNotificationUrlEtGardeLesParametres() throws IOException {
        List<String> queries = new CopyOnWriteArrayList<>();
        HttpServer server = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
        server.createContext("/hook", ex -> {
            queries.add(ex.getRequestURI().getQuery());
            ex.sendResponseHeaders(200, 2);
            try (OutputStream os = ex.getResponseBody()) {
                os.write("OK".getBytes());
            }
        });
        server.start();
        try {
            put("/mock/api/settings", "{\"forced_notification_url\":\"http://localhost:" + server.getAddress().getPort() + "/hook?src=mock\"}");
            long id = createPayment(token(), "CMD-N8", 1000).get("id").asLong();
            payerAction(id, "PAY");
            await("hook appelé", Duration.ofSeconds(5), () -> !queries.isEmpty());
            assertThat(queries.getFirst()).isEqualTo("src=mock&id=" + id);
        } finally {
            server.stop(0);
        }
    }

    @Test
    void marchandInjoignable() {
        put("/mock/api/settings", "{\"forced_notification_url\":\"http://localhost:1/rien\"}");
        long id = createPayment(token(), "CMD-N9", 1000).get("id").asLong();
        payerAction(id, "PAY");
        await("échec de connexion", Duration.ofSeconds(5), () -> deliveryStatuses(id).startsWith("RETRYING"));
        assertThat(detail(id).get("notifications").get(0).get("last_error").asString()).contains("joignable");
    }

    @Test
    void renvoiManuelEnPlusieursExemplaires() {
        long id = createPayment(token(), "CMD-N10", 1000).get("id").asLong();
        Resp r = post("/mock/api/payments/" + id + "/notifications", "{\"count\":2}");
        assertThat(r.status()).isEqualTo(200);
        await("2 notifications", Duration.ofSeconds(5), () -> received(id) == 2);
    }

    @Test
    void remboursementDeclencheUneNotification() {
        String t = token();
        long id = createPayment(t, "CMD-N11", 1000).get("id").asLong();
        payerAction(id, "PAY");
        await("notif PAID", Duration.ofSeconds(5), () -> received(id) == 1);
        postForm("/api/payments/payment/" + id + "/refund", "amount=1000", "Bearer " + t);
        await("notif REFUNDED", Duration.ofSeconds(5), () -> received(id) == 2);
    }
}
