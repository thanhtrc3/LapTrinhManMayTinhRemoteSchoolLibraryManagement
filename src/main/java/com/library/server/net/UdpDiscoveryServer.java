package com.library.server.net;

import java.io.IOException;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.InterfaceAddress;
import java.net.NetworkInterface;
import java.net.SocketException;
import java.net.SocketTimeoutException;
import java.net.UnknownHostException;
import java.nio.charset.StandardCharsets;
import java.util.Enumeration;

public class UdpDiscoveryServer implements AutoCloseable {
    public static final int DEFAULT_PORT = 8889;
    public static final String DISCOVERY_REQUEST = "DISCOVER_LIBRARY_SERVER";
    public static final String RESPONSE_PREFIX = "LIBRARY_SERVER:";

    private final DatagramSocket socket;
    private final String advertisedAddress;
    private final boolean explicitAddress;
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
        this.explicitAddress = advertisedAddress != null && !advertisedAddress.isBlank();
        this.advertisedAddress = this.explicitAddress
                ? advertisedAddress
                : resolveLocalAddress();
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
                String replyIp = explicitAddress ? advertisedAddress : resolveBestAddressForClient(request.getAddress());
                byte[] replyBytes = (RESPONSE_PREFIX + replyIp + ":" + advertisedTcpPort)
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

    private String resolveBestAddressForClient(InetAddress clientAddr) {
        if (clientAddr == null || clientAddr.isLoopbackAddress()) {
            return advertisedAddress;
        }
        byte[] clientBytes = clientAddr.getAddress();
        if (clientBytes.length != 4) {
            return advertisedAddress;
        }
        try {
            Enumeration<NetworkInterface> ifaces = NetworkInterface.getNetworkInterfaces();
            while (ifaces != null && ifaces.hasMoreElements()) {
                NetworkInterface iface = ifaces.nextElement();
                if (!iface.isUp() || iface.isLoopback()) {
                    continue;
                }
                for (InterfaceAddress ia : iface.getInterfaceAddresses()) {
                    if (ia.getAddress() instanceof Inet4Address ipv4) {
                        if (sameSubnet(ipv4.getAddress(), clientBytes, ia.getNetworkPrefixLength())) {
                            return ipv4.getHostAddress();
                        }
                    }
                }
            }
        } catch (Exception ignored) {
        }
        return advertisedAddress;
    }

    private static boolean sameSubnet(byte[] a, byte[] b, short prefixLen) {
        int fullBytes = prefixLen / 8;
        int remBits = prefixLen % 8;
        for (int i = 0; i < fullBytes; i++) {
            if (a[i] != b[i]) return false;
        }
        if (remBits > 0 && fullBytes < 4) {
            int mask = (0xFF << (8 - remBits)) & 0xFF;
            return (a[fullBytes] & mask) == (b[fullBytes] & mask);
        }
        return true;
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
