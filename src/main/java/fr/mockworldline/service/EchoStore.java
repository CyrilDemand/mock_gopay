package fr.mockworldline.service;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;

import org.springframework.stereotype.Component;

import fr.mockworldline.domain.ReceivedWebhook;

/** Webhooks reçus par le récepteur de test intégré (500 derniers, en mémoire). */
@Component
public class EchoStore {

    private static final int MAX = 500;
    private final Deque<ReceivedWebhook> received = new ArrayDeque<>();

    public synchronized void add(ReceivedWebhook n) {
        received.addFirst(n);
        while (received.size() > MAX) {
            received.removeLast();
        }
    }

    public synchronized List<ReceivedWebhook> list() {
        return new ArrayList<>(received);
    }

    public synchronized void clear() {
        received.clear();
    }
}
