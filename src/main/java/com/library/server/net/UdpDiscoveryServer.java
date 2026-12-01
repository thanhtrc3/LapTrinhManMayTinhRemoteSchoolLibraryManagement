package com.library.server.net;

import java.io.IOException;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.net.SocketException;
import java.net.SocketTimeoutException;
import java.net.UnknownHostException;
import java.nio.charset.StandardCharsets;

public class UdpDiscoveryServer implements AutoCloseable {
    public static final int DEFAULT_PORT = 8889;
    public static final String DISCOVERY_REQUEST = "DISCOVER_LIBRARY_SERVER";
    public static final String RESPONSE_PREFIX = "LIBRARY_SERVER:";

    private final DatagramSocket socket;
    private final String advertisedAddress;
    private final int advertisedTcpPort;
    private final Thread worker;
    private volatile boolean running;

    public UdpDiscoveryServer() throws SocketException {
        this(DEFAULT_PORT, LibraryServer.DEFAULT_TCP_PORT, resolveLocalAddress());
    }

    public UdpDiscoveryServer(int udpPort, int advertisedTcpPort) throws SocketException {
        this(udpPort, advertisedTcpPort, resolveLocalAddress());
    }

    public UdpDiscoveryServer(int udpPort, int advertisedTcpPort, String advertisedAddress) throws SocketException {
        this.advertisedTcpPort = advertisedTcpPort;
        this.advertisedAddress = advertisedAddress == null || advertisedAddress.isBlank()
                ? resolveLocalAddress()
                : advertisedAddress;
        this.socket = new DatagramSocket(udpPort);
        this.socket.setBroadcast(true);
        try {
            this.socket.setSoTimeout(500);
        } catch (SocketException ignored) {
        }
        this.worker = new Thread(this::receiveLoop, "udp-discovery-" + udpPort);
        this.worker.setDaemon(true);
    }

    public void start() {
        if (!running) {
            running = true;
            worker.start();
            System.out.println("[A3] UDP discovery listening on " + socket.getLocalPort()
                    + ", advertised=" + advertisedAddress + ":" + advertisedTcpPort);
        }
    }

    public void stop() {
        running = false;
        socket.close();
        try {
            worker.join(1000);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    public int getLocalPort() {
        return socket.getLocalPort();
    }

    public String getAdvertisedAddress() {
        return advertisedAddress;
    }

    private void receiveLoop() {
        byte[] buffer = new byte[1024];
        while (running) {
            try {
                DatagramPacket request = new DatagramPacket(buffer, buffer.length);
                socket.receive(request);
                String message = new String(request.getData(), request.getOffset(), request.getLength(), StandardCharsets.UTF_8).trim();
                if (!DISCOVERY_REQUEST.equals(message)) {
                    continue;
                }
                byte[] replyBytes = (RESPONSE_PREFIX + advertisedAddress + ":" + advertisedTcpPort)
                        .getBytes(StandardCharsets.UTF_8);
                DatagramPacket reply = new DatagramPacket(replyBytes, replyBytes.length,
                        request.getAddress(), request.getPort());
                socket.send(reply);
                System.out.println("[A3] discovery reply -> " + request.getAddress() + ":" + request.getPort());
            } catch (SocketTimeoutException ignored) {
            } catch (IOException e) {
                if (running) {
                    System.out.println("[A3] discovery error: " + e.getMessage());
                }
            }
        }
    }

    private static String resolveLocalAddress() {
        try {
            return InetAddress.getLocalHost().getHostAddress();
        } catch (UnknownHostException e) {
            return "127.0.0.1";
        }
    }

    @Override
    public void close() {
        stop();
    }
}
