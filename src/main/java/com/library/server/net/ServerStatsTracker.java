package com.library.server.net;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.ObjectOutputStream;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.concurrent.atomic.AtomicLong;

public class ServerStatsTracker {
    private static final int PING_WINDOW = 10;

    private final Deque<Long> pingSamples = new ArrayDeque<>();
    private final AtomicLong totalBytesSent = new AtomicLong();

    public void recordPing(long millis) {
        synchronized (pingSamples) {
            if (pingSamples.size() == PING_WINDOW) {
                pingSamples.removeFirst();
            }
            pingSamples.addLast(Math.max(0L, millis));
        }
    }

    public long getAveragePingMs() {
        synchronized (pingSamples) {
            if (pingSamples.isEmpty()) {
                return 0L;
            }
            long total = 0L;
            for (long sample : pingSamples) {
                total += sample;
            }
            return total / pingSamples.size();
        }
    }

    public void addBytesSent(long bytes) {
        if (bytes > 0) {
            totalBytesSent.addAndGet(bytes);
        }
    }

    public long getTotalBytesSent() {
        return totalBytesSent.get();
    }

    public static long serializedSize(Object value) {
        if (value == null) {
            return 0L;
        }
        ByteArrayOutputStream buffer = new ByteArrayOutputStream();
        try (ObjectOutputStream out = new ObjectOutputStream(buffer)) {
            out.writeObject(value);
            out.flush();
            return buffer.size();
        } catch (IOException e) {
            return 0L;
        }
    }
}
