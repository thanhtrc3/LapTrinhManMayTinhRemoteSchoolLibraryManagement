package com.library.server;

import com.library.common.model.Book;
import com.library.common.model.BookCopy;
import com.library.common.net.CommandType;
import com.library.common.net.RealtimeEvent;
import com.library.common.net.Request;
import com.library.common.net.Response;
import com.library.server.storage.DataStorage;

import java.io.Closeable;
import java.io.IOException;
import java.io.ObjectInputStream;
import java.io.ObjectOutputStream;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.net.Socket;
import java.net.SocketTimeoutException;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Map;

final class NetworkTestSupport {
    private NetworkTestSupport() {
    }

    static int freeTcpPort() throws IOException {
        try (Socket socket = new Socket()) {
            socket.bind(new java.net.InetSocketAddress(0));
            return socket.getLocalPort();
        }
    }

    static int freeUdpPort() throws IOException {
        try (DatagramSocket socket = new DatagramSocket(0)) {
            return socket.getLocalPort();
        }
    }

    static void keepSingleCopy(Path dataDir, int bookId) {
        DataStorage storage = new DataStorage(dataDir);
        for (Book book : storage.loadBooks()) {
            if (book.getId() == bookId) {
                book.setTotalCopies(1);
                book.setAvailableCopies(1);
            }
        }
        storage.saveBooks(storage.loadBooks());
        List<BookCopy> copies = new ArrayList<>();
        for (BookCopy copy : storage.loadCopies()) {
            if (copy.getBookId() == bookId && copies.isEmpty()) {
                copies.add(copy);
            } else if (copy.getBookId() != bookId) {
                copies.add(copy);
            }
        }
        storage.saveCopies(copies);
    }

    static final class RawClient implements Closeable {
        private final Socket socket;
        private final ObjectOutputStream out;
        private final ObjectInputStream in;
        private final Deque<RealtimeEvent> events = new ArrayDeque<>();
        private long nextRequestId;

        RawClient(int port) throws IOException {
            this.socket = new Socket(InetAddress.getLoopbackAddress(), port);
            this.socket.setSoTimeout(5000);
            this.out = new ObjectOutputStream(socket.getOutputStream());
            this.out.flush();
            this.in = new ObjectInputStream(socket.getInputStream());
        }

        Response send(CommandType command, Map<String, Object> payload) throws Exception {
            long requestId = ++nextRequestId;
            Request request = new Request(command, payload);
            request.setRequestId(requestId);
            write(request);
            while (true) {
                Object received = read();
                if (received instanceof RealtimeEvent event) {
                    events.addLast(event);
                    continue;
                }
                if (received instanceof Response response) {
                    if (response.getRequestId() == requestId) {
                        return response;
                    }
                    throw new AssertionError("Nhận Response với requestId không khớp: " + response.getRequestId());
                }
                throw new AssertionError("Nhận đối tượng không hợp lệ: " + received);
            }
        }

        void write(Request request) throws IOException {
            writeRaw(request);
        }

        void writeRaw(Object value) throws IOException {
            synchronized (out) {
                out.reset();
                out.writeObject(value);
                out.flush();
            }
        }

        Object sendRaw(Object value) throws Exception {
            writeRaw(value);
            return read();
        }

        Object read() throws Exception {
            return in.readObject();
        }

        RealtimeEvent readEvent(long timeoutMs) throws Exception {
            if (!events.isEmpty()) {
                return events.removeFirst();
            }
            socket.setSoTimeout((int) timeoutMs);
            try {
                while (true) {
                    Object received = read();
                    if (received instanceof RealtimeEvent event) {
                        return event;
                    }
                    if (received instanceof Response response) {
                        throw new AssertionError("Không mong đợi Response: " + response.getMessage());
                    }
                }
            } finally {
                socket.setSoTimeout(5000);
            }
        }

        boolean hasQueuedEvent(com.library.common.net.EventType type, String targetUsername) {
            return events.stream().anyMatch(event -> event.getType() == type
                    && (targetUsername == null || targetUsername.equals(event.getTargetUsername())));
        }

        void drainEvents() throws Exception {
            events.clear();
            socket.setSoTimeout(120);
            try {
                while (true) {
                    Object received = read();
                    if (received instanceof RealtimeEvent event) {
                        events.addLast(event);
                    }
                }
            } catch (SocketTimeoutException ignored) {
            } finally {
                socket.setSoTimeout(5000);
            }
        }

        @Override
        public void close() throws IOException {
            socket.close();
        }
    }
}
