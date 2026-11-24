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
                String ip = text.substring(DISCOVERY_PREFIX.length()).trim();
                if (!ip.isEmpty()) {
                    return ip;
                }
                return response.getAddress().getHostAddress();
            }
        } catch (Exception ignored) {
        }
        return null;
    }
}
