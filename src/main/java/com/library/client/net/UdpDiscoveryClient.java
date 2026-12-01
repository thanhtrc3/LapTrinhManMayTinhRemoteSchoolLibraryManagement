package com.library.client.net;

import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.nio.charset.StandardCharsets;

/**
 * Tự động tìm kiếm địa chỉ IP của Server trong mạng LAN qua UDP Broadcast (cổng 8889).
 */
public class UdpDiscoveryClient {
    public static final int DISCOVERY_PORT = 8889;
    public static final String DISCOVERY_REQUEST = "DISCOVER_LIBRARY_SERVER";
    public static final String DISCOVERY_PREFIX = "LIBRARY_SERVER:";
    private static final int DEFAULT_TIMEOUT_MS = 2_000;

    private UdpDiscoveryClient() {
    }

    public static String discoverServerIp() {
        return discoverServerIp(DISCOVERY_PORT, DEFAULT_TIMEOUT_MS);
    }

    public static String discoverServerIp(int timeoutMs) {
        return discoverServerIp(DISCOVERY_PORT, timeoutMs);
    }

    public static String discoverServerIp(int port, int timeoutMs) {
        String[] endpoint = discoverServerEndpoint(port, timeoutMs);
        return endpoint != null ? endpoint[0] : null;
    }

    public static String[] discoverServerEndpoint(int timeoutMs) {
        return discoverServerEndpoint(DISCOVERY_PORT, timeoutMs);
    }

    /**
     * Trả về mảng {ip, port} khi tìm thấy Server (hỗ trợ cả "LIBRARY_SERVER:ip:port" và định dạng cũ "LIBRARY_SERVER:ip").
     */
    public static String[] discoverServerEndpoint(int port, int timeoutMs) {
        byte[] payload = DISCOVERY_REQUEST.getBytes(StandardCharsets.UTF_8);
        try (DatagramSocket socket = new DatagramSocket()) {
            socket.setBroadcast(true);
            socket.setSoTimeout(Math.max(200, timeoutMs));

            // Gửi tới địa chỉ broadcast LAN và loopback (để test 1 máy vẫn tìm thấy)
            try {
                DatagramPacket broadcastPacket = new DatagramPacket(
                        payload, payload.length, InetAddress.getByName("255.255.255.255"), port);
                socket.send(broadcastPacket);
            } catch (Exception ignored) {
            }
            try {
                DatagramPacket localPacket = new DatagramPacket(
                        payload, payload.length, InetAddress.getByName("127.0.0.1"), port);
                socket.send(localPacket);
            } catch (Exception ignored) {
            }

            byte[] buffer = new byte[256];
            DatagramPacket response = new DatagramPacket(buffer, buffer.length);
            socket.receive(response);

            String text = new String(response.getData(), response.getOffset(), response.getLength(), StandardCharsets.UTF_8).trim();
            if (text.startsWith(DISCOVERY_PREFIX)) {
                String body = text.substring(DISCOVERY_PREFIX.length()).trim();
                String ip = body;
                String tcpPort = null;
                int lastColon = body.lastIndexOf(':');
                if (lastColon > 0 && lastColon < body.length() - 1) {
                    String candidatePort = body.substring(lastColon + 1).trim();
                    try {
                        int parsed = Integer.parseInt(candidatePort);
                        if (parsed >= 1 && parsed <= 65535) {
                            ip = body.substring(0, lastColon).trim();
                            tcpPort = String.valueOf(parsed);
                        }
                    } catch (NumberFormatException ignored) {
                    }
                }
                if (ip.isEmpty()) {
                    ip = response.getAddress().getHostAddress();
                }
                return new String[]{ip, tcpPort};
            }
        } catch (Exception ignored) {
        }
        return null;
    }
}
