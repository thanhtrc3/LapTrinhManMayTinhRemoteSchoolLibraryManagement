package com.library.server;

import com.library.client.net.UdpDiscoveryClient;
import com.library.server.net.LibraryServer;
import com.library.server.net.UdpDiscoveryServer;
import com.library.server.service.LibraryService;
import com.library.server.storage.DataStorage;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.net.SocketTimeoutException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

class UdpDiscoveryTest {
    @TempDir
    Path tempDir;

    @Test
    void discoveryRepliesWithServerAddressAndSourcePort() throws Exception {
        LibraryServer server = newServer();
        server.start();
        try (DatagramSocket client = new DatagramSocket()) {
            client.setSoTimeout(2000);
            byte[] request = UdpDiscoveryServer.DISCOVERY_REQUEST.getBytes(StandardCharsets.UTF_8);
            client.send(new DatagramPacket(request, request.length,
                    InetAddress.getLoopbackAddress(), server.getUdpPort()));

            DatagramPacket reply = new DatagramPacket(new byte[512], 512);
            client.receive(reply);
            String message = new String(reply.getData(), reply.getOffset(), reply.getLength(), StandardCharsets.UTF_8);
            assertEquals(UdpDiscoveryServer.RESPONSE_PREFIX + "127.0.0.1:" + server.getTcpPort(), message);
            assertEquals(server.getUdpPort(), reply.getPort());
            assertEquals(InetAddress.getLoopbackAddress(), reply.getAddress());

            String[] endpoint = UdpDiscoveryClient.discoverServerEndpoint(server.getUdpPort(), 1500);
            assertNotNull(endpoint);
            assertEquals("127.0.0.1", endpoint[0]);
            assertEquals(String.valueOf(server.getTcpPort()), endpoint[1]);
        } finally {
            server.stop();
        }
    }

    @Test
    void unknownDatagramIsIgnoredAndStopClosesSocket() throws Exception {
        LibraryServer server = newServer();
        server.start();
        int udpPort = server.getUdpPort();
        try (DatagramSocket client = new DatagramSocket()) {
            client.setSoTimeout(300);
            byte[] unknown = "KHONG_PHAI_DISCOVER".getBytes(StandardCharsets.UTF_8);
            client.send(new DatagramPacket(unknown, unknown.length,
                    InetAddress.getLoopbackAddress(), udpPort));
            assertThrows(SocketTimeoutException.class,
                    () -> client.receive(new DatagramPacket(new byte[256], 256)));
        }
        server.stop();
        assertFalse(server.isRunning());
        assertFalse(server.getDiscoveryServer().getAdvertisedAddress().isBlank());
    }

    private LibraryServer newServer() throws Exception {
        LibraryService service = new LibraryService(new DataStorage(tempDir));
        return new LibraryServer(NetworkTestSupport.freeTcpPort(), service,
                NetworkTestSupport.freeUdpPort(), "127.0.0.1", "224.0.0.100", 9999);
    }
}
