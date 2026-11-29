package com.library.server.net;

import com.library.common.net.MulticastMessage;
import com.library.common.net.RealtimeEvent;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.ObjectOutputStream;
import java.net.DatagramPacket;
import java.net.InetAddress;
import java.net.MulticastSocket;

public class MulticastAnnouncementService implements AutoCloseable {
    public static final String DEFAULT_GROUP = "224.0.0.100";
    public static final int DEFAULT_PORT = 9999;

    private final InetAddress group;
    private final int port;
    private final String sender;
    private final MulticastSocket socket;

    public MulticastAnnouncementService() throws IOException {
        this(DEFAULT_GROUP, DEFAULT_PORT, "LibraryServer");
    }

    public MulticastAnnouncementService(String groupAddress, int port, String sender) throws IOException {
        this.group = InetAddress.getByName(groupAddress == null || groupAddress.isBlank() ? DEFAULT_GROUP : groupAddress);
        this.port = port;
        this.sender = sender == null || sender.isBlank() ? "LibraryServer" : sender;
        this.socket = new MulticastSocket();
        this.socket.setTimeToLive(1);
    }

    public void announce(String title, String content) throws IOException {
        send(new MulticastMessage(title, content, System.currentTimeMillis(), sender));
    }

    public void send(MulticastMessage message) throws IOException {
        if (message == null) {
            return;
        }
        ByteArrayOutputStream buffer = new ByteArrayOutputStream();
        try (ObjectOutputStream out = new ObjectOutputStream(buffer)) {
            out.writeObject(message);
            out.flush();
        }
        byte[] bytes = buffer.toByteArray();
        socket.send(new DatagramPacket(bytes, bytes.length, group, port));
    }

    public void sendEvent(RealtimeEvent event) throws IOException {
        if (event == null || event.getType() == null) {
            return;
        }
        announce(event.getType().name(), event.getMessage());
    }

    public int getTimeToLive() throws IOException {
        return socket.getTimeToLive();
    }

    public void stop() {
        socket.close();
    }

    @Override
    public void close() {
        stop();
    }
}
