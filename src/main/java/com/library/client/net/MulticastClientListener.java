package com.library.client.net;

import com.library.common.net.MulticastMessage;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.ObjectInputStream;
import java.net.DatagramPacket;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.MulticastSocket;
import java.nio.charset.StandardCharsets;
import java.util.function.Consumer;

/**
 * Luồng daemon lắng nghe thông báo toàn trường qua UDP Multicast (mặc định 224.0.0.100:9999).
 * Khi gặp lỗi mạng chỉ ghi log, tuyệt đối không làm crash ứng dụng Client.
 */
public class MulticastClientListener implements AutoCloseable {
    public static final String DEFAULT_GROUP = "224.0.0.100";
    public static final int DEFAULT_PORT = 9999;

    private final String groupAddress;
    private final int port;
    private final Consumer<MulticastMessage> messageConsumer;

    private volatile boolean running;
    private volatile MulticastSocket socket;
    private Thread listenerThread;

    public MulticastClientListener(Consumer<MulticastMessage> messageConsumer) {
        this(DEFAULT_GROUP, DEFAULT_PORT, messageConsumer);
    }

    public MulticastClientListener(String groupAddress, int port, Consumer<MulticastMessage> messageConsumer) {
        this.groupAddress = (groupAddress == null || groupAddress.isBlank()) ? DEFAULT_GROUP : groupAddress.trim();
        this.port = port > 0 ? port : DEFAULT_PORT;
        this.messageConsumer = messageConsumer;
    }

    public synchronized void start() {
        if (running) {
            return;
        }
        running = true;
        listenerThread = new Thread(this::listenLoop, "library-multicast-listener");
        listenerThread.setDaemon(true);
        listenerThread.start();
    }

    @SuppressWarnings("deprecation")
    private void listenLoop() {
        InetAddress group = null;
        try {
            MulticastSocket ms = new MulticastSocket(null);
            ms.setReuseAddress(true);
            ms.bind(new InetSocketAddress(port));
            group = InetAddress.getByName(groupAddress);
            ms.joinGroup(group);
            this.socket = ms;

            byte[] buffer = new byte[8192];
            while (running && !ms.isClosed()) {
                DatagramPacket packet = new DatagramPacket(buffer, buffer.length);
                ms.receive(packet);
                MulticastMessage msg = decodePacket(packet);
                if (msg != null && messageConsumer != null) {
                    try {
                        messageConsumer.accept(msg);
                    } catch (Exception callbackEx) {
                        System.err.println("[MulticastClientListener] Lỗi xử lý thông báo: " + callbackEx.getMessage());
                    }
                }
            }
        } catch (IOException ex) {
            if (running) {
                System.err.println("[MulticastClientListener] Không thể nhận UDP Multicast (" + groupAddress + ":" + port + "): " + ex.getMessage());
            }
        } finally {
            closeSocketQuietly(group);
        }
    }

    public static MulticastMessage decodePacket(DatagramPacket packet) {
        if (packet == null || packet.getLength() <= 0) {
            return null;
        }
        byte[] data = packet.getData();
        int offset = packet.getOffset();
        int length = packet.getLength();

        try (ObjectInputStream ois = new ObjectInputStream(new ByteArrayInputStream(data, offset, length))) {
            Object obj = ois.readObject();
            if (obj instanceof MulticastMessage mm) {
                return mm;
            }
        } catch (Exception ignored) {
            // Fallback nếu bên gửi truyền chuỗi UTF-8 thuần
            String raw = new String(data, offset, length, StandardCharsets.UTF_8).trim();
            if (!raw.isEmpty()) {
                int sep = raw.indexOf(" — ");
                if (sep < 0) sep = raw.indexOf("|");
                if (sep >= 0) {
                    String title = raw.substring(0, sep).trim();
                    String content = raw.substring(sep + (raw.charAt(sep) == '|' ? 1 : 3)).trim();
                    return new MulticastMessage(title, content, System.currentTimeMillis(), "Server");
                }
                return new MulticastMessage("Thông báo", raw, System.currentTimeMillis(), "Server");
            }
        }
        return null;
    }

    @SuppressWarnings("deprecation")
    private void closeSocketQuietly(InetAddress group) {
        MulticastSocket ms = this.socket;
        this.socket = null;
        if (ms != null) {
            try {
                if (group != null && !ms.isClosed()) {
                    ms.leaveGroup(group);
                }
            } catch (Exception ignored) {
            }
            try {
                ms.close();
            } catch (Exception ignored) {
            }
        }
    }

    public synchronized void stop() {
        running = false;
        closeSocketQuietly(null);
    }

    @Override
    public void close() {
        stop();
    }
}
