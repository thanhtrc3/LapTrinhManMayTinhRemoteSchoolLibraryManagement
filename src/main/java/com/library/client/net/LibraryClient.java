package com.library.client.net;

import com.library.client.config.ClientConfig;
import com.library.common.model.Role;
import com.library.common.net.CommandType;
import com.library.common.net.RealtimeEvent;
import com.library.common.net.Request;
import com.library.common.net.Response;

import java.io.IOException;
import java.io.ObjectInputStream;
import java.io.ObjectOutputStream;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.SocketTimeoutException;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Kết nối TCP duy trì (Persistent Connection) phía Client:
 * - Luôn tạo ObjectOutputStream + flush() trước ObjectInputStream để tránh deadlock.
 * - Một luồng daemon đọc liên tục, phân biệt Response (theo requestId) và RealtimeEvent.
 * - API đồng bộ send(Request) chờ phản hồi bằng wait/notify trên ConcurrentHashMap với timeout 10s.
 */
public class LibraryClient implements AutoCloseable {
    private static final int CONNECT_TIMEOUT_MS = 5_000;
    private static final long REQUEST_TIMEOUT_MS = 10_000L;
    private static final int PING_TIMEOUT_MS = 2_000;
    private static final long HEARTBEAT_INTERVAL_MS = 3_000L;
    private static final long HEARTBEAT_TIMEOUT_MS = 3_000L;

    private Socket socket;
    private ObjectOutputStream out;
    private ObjectInputStream in;

    private final Object sendLock = new Object();
    private final AtomicLong requestIdGenerator = new AtomicLong(0);
    private final ConcurrentHashMap<Long, Response> pendingResponses = new ConcurrentHashMap<>();
    private final Set<Long> waitingRequestIds = ConcurrentHashMap.newKeySet();
    private final CopyOnWriteArrayList<RealtimeListener> listeners = new CopyOnWriteArrayList<>();

    private volatile boolean connected;
    private volatile boolean manualDisconnect;
    private final AtomicBoolean disconnectNotified = new AtomicBoolean(false);
    private volatile IOException disconnectCause;
    private volatile String lastHost;
    private volatile int lastPort = ClientConfig.DEFAULT_PORT;
    private volatile String lastUsername;
    private volatile String lastPassword;
    private Thread readerThread;
    private Thread heartbeatThread;

    public synchronized void connect(String host, int port) throws IOException {
        if (connected) {
            disconnect();
        }
        String resolvedHost = ClientConfig.resolveHost(host);
        int resolvedPort = (port >= 1 && port <= 65535) ? port : ClientConfig.DEFAULT_PORT;

        Socket s = new Socket();
        try {
            s.connect(new InetSocketAddress(resolvedHost, resolvedPort), CONNECT_TIMEOUT_MS);
            // FIXME stream order: ALWAYS create ObjectOutputStream + flush() BEFORE ObjectInputStream
            ObjectOutputStream oos = new ObjectOutputStream(s.getOutputStream());
            oos.flush();
            ObjectInputStream ois = new ObjectInputStream(s.getInputStream());

            this.socket = s;
            this.out = oos;
            this.in = ois;
            this.lastHost = resolvedHost;
            this.lastPort = resolvedPort;
            this.disconnectCause = null;
            this.manualDisconnect = false;
            this.disconnectNotified.set(false);
            this.connected = true;

            this.readerThread = new Thread(this::readLoop, "library-client-reader");
            this.readerThread.setDaemon(true);
            this.readerThread.start();

            final Socket boundSocket = s;
            this.heartbeatThread = new Thread(() -> heartbeatLoop(boundSocket), "library-client-heartbeat");
            this.heartbeatThread.setDaemon(true);
            this.heartbeatThread.start();
        } catch (IOException e) {
            try {
                s.close();
            } catch (IOException ignored) {
            }
            throw e;
        }
    }

    private void readLoop() {
        try {
            while (connected) {
                Object obj = in.readObject();
                if (obj instanceof Response response) {
                    synchronized (pendingResponses) {
                        if (waitingRequestIds.contains(response.getRequestId())) {
                            pendingResponses.put(response.getRequestId(), response);
                            pendingResponses.notifyAll();
                        }
                    }
                } else if (obj instanceof RealtimeEvent event) {
                    dispatchEvent(event);
                }
            }
        } catch (IOException e) {
            if (connected) {
                disconnectCause = e;
            }
        } catch (ClassNotFoundException e) {
            if (connected) {
                disconnectCause = new IOException("Không đọc được gói tin từ server", e);
            }
        } finally {
            if (!manualDisconnect) {
                handleUnexpectedDisconnect(disconnectCause);
            } else {
                connected = false;
                synchronized (pendingResponses) {
                    pendingResponses.notifyAll();
                }
            }
        }
    }

    private void heartbeatLoop(Socket boundSocket) {
        while (connected && this.socket == boundSocket && !manualDisconnect) {
            try {
                Thread.sleep(HEARTBEAT_INTERVAL_MS);
            } catch (InterruptedException e) {
                return;
            }
            if (!connected || this.socket != boundSocket || manualDisconnect) {
                return;
            }
            try {
                Response pong = send(new Request(CommandType.PING, null), HEARTBEAT_TIMEOUT_MS);
                if (pong == null || !pong.isOk()) {
                    handleUnexpectedDisconnect(new IOException("Server không phản hồi PING"));
                    return;
                }
            } catch (IOException e) {
                if (!manualDisconnect && this.socket == boundSocket) {
                    handleUnexpectedDisconnect(e);
                }
                return;
            }
        }
    }

    private void handleUnexpectedDisconnect(IOException cause) {
        if (manualDisconnect) {
            return;
        }
        if (cause != null && disconnectCause == null) {
            disconnectCause = cause;
        }
        connected = false;
        Socket s = this.socket;
        if (s != null && !s.isClosed()) {
            try {
                s.close();
            } catch (IOException ignored) {
            }
        }
        synchronized (pendingResponses) {
            pendingResponses.notifyAll();
        }
        if (disconnectNotified.compareAndSet(false, true)) {
            dispatchDisconnected(disconnectCause);
        }
    }

    private void dispatchEvent(RealtimeEvent event) {
        for (RealtimeListener listener : listeners) {
            try {
                listener.onEvent(event);
            } catch (Exception ignored) {
                // Không để lỗi phía UI/listener làm dừng luồng đọc socket
            }
        }
    }

    private void dispatchDisconnected(IOException cause) {
        for (RealtimeListener listener : listeners) {
            try {
                listener.onDisconnected(cause);
            } catch (Exception ignored) {
            }
        }
    }

    public Response send(Request request) throws IOException {
        return send(request, REQUEST_TIMEOUT_MS);
    }

    private Response send(Request request, long timeoutMs) throws IOException {
        if (request == null) {
            throw new IllegalArgumentException("Request không được null");
        }
        if (!connected) {
            throw new IOException("Chưa kết nối tới server");
        }

        long id = requestIdGenerator.incrementAndGet();
        request.setRequestId(id);
        waitingRequestIds.add(id);

        try {
            synchronized (sendLock) {
                if (!connected) {
                    throw new IOException("Mất kết nối tới server", disconnectCause);
                }
                try {
                    out.reset();
                    out.writeObject(request);
                    out.flush();
                } catch (IOException writeEx) {
                    handleUnexpectedDisconnect(writeEx);
                    throw writeEx;
                }
            }

            long deadlineNanos = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(timeoutMs);
            synchronized (pendingResponses) {
                while (true) {
                    Response response = pendingResponses.remove(id);
                    if (response != null) {
                        return response;
                    }
                    if (!connected) {
                        throw new IOException("Mất kết nối tới server", disconnectCause);
                    }
                    long remainingMs = TimeUnit.NANOSECONDS.toMillis(deadlineNanos - System.nanoTime());
                    if (remainingMs <= 0) {
                        SocketTimeoutException timeoutEx = new SocketTimeoutException(
                                "Hết thời gian chờ phản hồi từ server (" + (timeoutMs / 1000) + "s)");
                        handleUnexpectedDisconnect(timeoutEx);
                        throw timeoutEx;
                    }
                    try {
                        pendingResponses.wait(remainingMs);
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                        throw new IOException("Bị gián đoạn khi chờ phản hồi từ server", e);
                    }
                }
            }
        } finally {
            waitingRequestIds.remove(id);
            pendingResponses.remove(id);
        }
    }

    public Response send(CommandType command, Map<String, Object> payload) throws IOException {
        return send(new Request(command, payload));
    }

    public Response send(CommandType command) throws IOException {
        return send(new Request(command, null));
    }

    public Response login(String username, String password) throws IOException {
        Map<String, Object> payload = new HashMap<>();
        payload.put("username", username);
        payload.put("password", password);
        Response response = send(CommandType.LOGIN, payload);
        if (response != null && response.isOk()) {
            this.lastUsername = username;
            this.lastPassword = password;
        }
        return response;
    }

    public Response changePassword(String oldPassword, String newPassword) throws IOException {
        Map<String, Object> payload = new HashMap<>();
        payload.put("oldPassword", oldPassword);
        payload.put("newPassword", newPassword);
        Response response = send(CommandType.CHANGE_PASSWORD, payload);
        if (response != null && response.isOk()) {
            this.lastPassword = newPassword;
        }
        return response;
    }

    public synchronized Response reconnectAndLogin() throws IOException {
        if (lastHost == null || lastHost.isBlank()) {
            throw new IOException("Không có thông tin máy chủ để kết nối lại");
        }
        connect(lastHost, lastPort);
        if (lastUsername != null && lastPassword != null) {
            return login(lastUsername, lastPassword);
        }
        return send(CommandType.PING);
    }

    public void addListener(RealtimeListener listener) {
        if (listener != null) {
            listeners.addIfAbsent(listener);
        }
    }

    public void removeListener(RealtimeListener listener) {
        listeners.remove(listener);
    }

    public boolean isConnected() {
        return connected && socket != null && !socket.isClosed();
    }

    public synchronized void disconnect() {
        manualDisconnect = true;
        connected = false;
        if (heartbeatThread != null) {
            heartbeatThread.interrupt();
            heartbeatThread = null;
        }
        if (socket != null) {
            try {
                socket.close();
            } catch (IOException ignored) {
            }
            socket = null;
        }
        out = null;
        in = null;
        synchronized (pendingResponses) {
            waitingRequestIds.clear();
            pendingResponses.clear();
            pendingResponses.notifyAll();
        }
    }

    @Override
    public void close() {
        disconnect();
    }

    /**
     * Mở socket riêng kiểm tra server còn hoạt động: gửi PING và chờ tối đa 2 giây.
     */
    public static boolean testConnection(String host, int port) {
        String resolvedHost = ClientConfig.resolveHost(host);
        int resolvedPort = (port >= 1 && port <= 65535) ? port : ClientConfig.DEFAULT_PORT;

        try (Socket probe = new Socket()) {
            probe.connect(new InetSocketAddress(resolvedHost, resolvedPort), PING_TIMEOUT_MS);
            probe.setSoTimeout(PING_TIMEOUT_MS);

            // FIXME stream order: ALWAYS create ObjectOutputStream + flush() BEFORE ObjectInputStream
            ObjectOutputStream oos = new ObjectOutputStream(probe.getOutputStream());
            oos.flush();
            ObjectInputStream ois = new ObjectInputStream(probe.getInputStream());

            Request ping = new Request(CommandType.PING, null);
            ping.setRequestId(1L);
            oos.reset();
            oos.writeObject(ping);
            oos.flush();

            Object obj = ois.readObject();
            return obj instanceof Response response && response.isOk();
        } catch (Exception e) {
            return false;
        }
    }

    /**
     * Mở socket riêng gửi yêu cầu Quên mật khẩu (MSSV + Vai trò) trước khi đăng nhập.
     */
    public static Response requestPasswordReset(String host, int port, String username, Role role) throws IOException {
        String resolvedHost = ClientConfig.resolveHost(host);
        int resolvedPort = (port >= 1 && port <= 65535) ? port : ClientConfig.DEFAULT_PORT;

        try (Socket probe = new Socket()) {
            probe.connect(new InetSocketAddress(resolvedHost, resolvedPort), CONNECT_TIMEOUT_MS);
            probe.setSoTimeout((int) REQUEST_TIMEOUT_MS);

            ObjectOutputStream oos = new ObjectOutputStream(probe.getOutputStream());
            oos.flush();
            ObjectInputStream ois = new ObjectInputStream(probe.getInputStream());

            Map<String, Object> payload = new HashMap<>();
            payload.put("username", username);
            payload.put("role", role != null ? role.name() : "");
            Request req = new Request(CommandType.FORGOT_PASSWORD, payload);
            req.setRequestId(1L);
            oos.reset();
            oos.writeObject(req);
            oos.flush();

            Object obj = ois.readObject();
            if (obj instanceof Response response) {
                return response;
            }
            throw new IOException("Phản hồi không hợp lệ từ server");
        } catch (ClassNotFoundException e) {
            throw new IOException("Không đọc được phản hồi từ server", e);
        }
    }
}
