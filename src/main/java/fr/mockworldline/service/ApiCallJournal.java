package fr.mockworldline.service;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;

import org.springframework.stereotype.Component;

import fr.mockworldline.domain.ApiCall;

/** Journal des derniers appels à l'API /v2 (en mémoire), pour comprendre ce qu'envoie l'application marchande. */
@Component
public class ApiCallJournal {

    private static final int MAX = 500;
    private final Deque<ApiCall> calls = new ArrayDeque<>();
    private final AtomicLong seq = new AtomicLong();

    public long nextId() {
        return seq.incrementAndGet();
    }

    public synchronized void add(ApiCall c) {
        calls.addFirst(c);
        while (calls.size() > MAX) {
            calls.removeLast();
        }
    }

    public synchronized List<ApiCall> list() {
        return new ArrayList<>(calls);
    }

    public synchronized ApiCall get(long id) {
        return calls.stream().filter(c -> c.id() == id).findFirst().orElse(null);
    }

    public synchronized void clear() {
        calls.clear();
    }
}
