package fr.mockworldline;

import java.io.IOException;
import java.io.InputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executors;

import com.onlinepayments.communication.RequestHeader;
import com.onlinepayments.domain.WebhooksEvent;
import com.onlinepayments.json.DefaultMarshaller;
import com.onlinepayments.webhooks.InMemorySecretKeyStore;
import com.onlinepayments.webhooks.WebhooksHelper;
import com.sun.net.httpserver.HttpServer;

/**
 * Endpoint webhook d'une « application marchande » de test : enregistre les requêtes brutes reçues
 * et les vérifie avec le WebhooksHelper du SDK officiel, comme le ferait l'application réelle.
 */
public final class WebhookReceiver implements AutoCloseable {

    public record Received(String body, Map<String, List<String>> headers) {

        public String header(String name) {
            return headers.entrySet().stream().filter(e -> e.getKey().equalsIgnoreCase(name))
                    .map(e -> e.getValue().getFirst()).findFirst().orElse(null);
        }

        /** Vérifie la signature avec la clé webhook donnée puis désérialise l'évènement (lève une exception si invalide). */
        public WebhooksEvent verify(String keyId, String secret) {
            InMemorySecretKeyStore.INSTANCE.clear();
            InMemorySecretKeyStore.INSTANCE.storeSecretKey(keyId, secret);
            List<RequestHeader> list = new ArrayList<>();
            headers.forEach((k, values) -> values.forEach(v -> list.add(new RequestHeader(k, v))));
            return new WebhooksHelper(DefaultMarshaller.INSTANCE, InMemorySecretKeyStore.INSTANCE)
                    .unmarshal(body.getBytes(StandardCharsets.UTF_8), list);
        }
    }

    private final HttpServer server;
    private final List<Received> received = new CopyOnWriteArrayList<>();
    private final Deque<Integer> statuses = new ArrayDeque<>();

    public WebhookReceiver() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.setExecutor(Executors.newVirtualThreadPerTaskExecutor());
        server.createContext("/webhooks", exchange -> {
            byte[] body;
            try (InputStream in = exchange.getRequestBody()) {
                body = in.readAllBytes();
            }
            Map<String, List<String>> headers = new java.util.LinkedHashMap<>();
            exchange.getRequestHeaders().forEach((k, v) -> headers.put(k, List.copyOf(v)));
            int status;
            synchronized (statuses) {
                status = statuses.isEmpty() ? 200 : statuses.poll();
            }
            received.add(new Received(new String(body, StandardCharsets.UTF_8), headers));
            exchange.sendResponseHeaders(status, -1);
            exchange.close();
        });
        server.start();
    }

    public String url() {
        return "http://127.0.0.1:" + server.getAddress().getPort() + "/webhooks";
    }

    /** Codes de réponse des prochaines requêtes (puis 200). */
    public void respondWith(Integer... codes) {
        synchronized (statuses) {
            statuses.addAll(List.of(codes));
        }
    }

    public List<Received> received() {
        return List.copyOf(received);
    }

    @Override
    public void close() {
        server.stop(0);
    }
}
