package fr.mockgopay.service;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;

import org.springframework.stereotype.Component;

import fr.mockgopay.domain.ReceivedNotification;

/** Notifications reçues par le récepteur de test intégré (500 dernières, en mémoire). */
@Component
public class EchoStore {

    private static final int MAX = 500;
    private final Deque<ReceivedNotification> received = new ArrayDeque<>();

    public synchronized void add(ReceivedNotification n) {
        received.addFirst(n);
        while (received.size() > MAX) {
            received.removeLast();
        }
    }

    public synchronized List<ReceivedNotification> list() {
        return new ArrayList<>(received);
    }

    public synchronized void clear() {
        received.clear();
    }
}
