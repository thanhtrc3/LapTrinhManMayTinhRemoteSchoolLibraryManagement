package com.library.server;

import com.library.client.net.LibraryClient;
import com.library.client.net.RealtimeListener;
import com.library.common.model.AuditAction;
import com.library.common.net.CommandType;
import com.library.common.net.RealtimeEvent;
import com.library.common.net.Response;
import com.library.common.net.ResponseStatus;
import com.library.common.net.ServerStats;
import com.library.server.net.LibraryServer;
import com.library.server.service.LibraryService;
import com.library.server.storage.DataStorage;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

class ServerStatsTest {
    @TempDir
    Path tempDir;

    @Test
    void statsReportOnlineClientsPingAndSentBytesAndEnforceLibrarianRole() throws Exception {
        LibraryServer server = newServer();
        server.start();
        try (NetworkTestSupport.RawClient admin = new NetworkTestSupport.RawClient(server.getTcpPort());
             NetworkTestSupport.RawClient student = new NetworkTestSupport.RawClient(server.getTcpPort())) {
            assertEquals(ResponseStatus.OK, admin.send(CommandType.LOGIN,
                    Map.of("username", "admin", "password", "admin123")).getStatus());
            assertEquals(ResponseStatus.OK, student.send(CommandType.LOGIN,
                    Map.of("username", "sv002", "password", "123")).getStatus());

            // Sinh viên không được phép gọi các lệnh quản trị toàn trường
            assertEquals(ResponseStatus.UNAUTHORIZED, student.send(CommandType.GET_SERVER_STATS, Map.of()).getStatus());
            assertEquals(ResponseStatus.UNAUTHORIZED, student.send(CommandType.GET_ALL_BORROWS, Map.of()).getStatus());
            assertEquals(ResponseStatus.UNAUTHORIZED, student.send(CommandType.GET_ALL_RESERVATIONS, Map.of()).getStatus());

            // QA-04: Thủ thư không được gọi các lệnh mượn/đặt trước/gia hạn dành cho sinh viên
            assertEquals(ResponseStatus.UNAUTHORIZED, admin.send(CommandType.BORROW, Map.of("bookId", 1, "days", 14)).getStatus());
            assertEquals(ResponseStatus.UNAUTHORIZED, admin.send(CommandType.RESERVE, Map.of("bookId", 1)).getStatus());
            assertEquals(ResponseStatus.UNAUTHORIZED, admin.send(CommandType.RENEW, Map.of("borrowRecordId", 1L)).getStatus());

            Response stats = admin.send(CommandType.GET_SERVER_STATS, Map.of());
            assertEquals(ResponseStatus.OK, stats.getStatus());
            assertTrue(stats.getData() instanceof ServerStats data);
            ServerStats snapshot = (ServerStats) stats.getData();
            assertEquals(2, snapshot.getOnlineClients());
            assertEquals(2, snapshot.getClientAddresses().size());
            assertTrue(snapshot.getClientAddresses().stream().anyMatch(a -> a.contains("127.0.0.1")));
            assertTrue(snapshot.getAvgPingMs() >= 0);

            for (int i = 0; i < 3; i++) {
                assertEquals(ResponseStatus.OK, student.send(CommandType.PING, Map.of()).getStatus());
            }
            Response download = student.send(CommandType.DOWNLOAD_EBOOK, Map.of("bookId", 2));
            assertEquals(ResponseStatus.OK, download.getStatus());

            Response updated = admin.send(CommandType.GET_SERVER_STATS, Map.of());
            ServerStats after = (ServerStats) updated.getData();
            assertTrue(after.getTotalBytesSent() > snapshot.getTotalBytesSent());
            assertTrue(after.getAvgPingMs() >= 0);
        } finally {
            server.stop();
        }
    }

    @Test
    void fiftyFirstClientConnectsWithoutTimeout() throws Exception {
        LibraryServer server = newServer();
        server.start();
        List<NetworkTestSupport.RawClient> clients = new ArrayList<>();
        try {
            for (int i = 0; i < 51; i++) {
                NetworkTestSupport.RawClient client = new NetworkTestSupport.RawClient(server.getTcpPort());
                clients.add(client);
                Response ping = client.send(CommandType.PING, Map.of());
                assertEquals(ResponseStatus.OK, ping.getStatus(), "Client #" + (i + 1) + " phải phản hồi OK không bị timeout");
            }
            assertEquals(51, server.createStats().getOnlineClients());
        } finally {
            for (NetworkTestSupport.RawClient c : clients) {
                try {
                    c.close();
                } catch (Exception ignored) {
                }
            }
            server.stop();
        }
    }

    @Test
    void clientNotifiesOnDisconnectAndCanReconnectAndLogin() throws Exception {
        int tcpPort = NetworkTestSupport.freeTcpPort();
        DataStorage storage = new DataStorage(tempDir);
        LibraryService service = new LibraryService(storage);
        LibraryServer server = new LibraryServer(tcpPort, service,
                NetworkTestSupport.freeUdpPort(), "127.0.0.1", "224.0.0.100", 9999);
        server.start();

        CountDownLatch disconnectedLatch = new CountDownLatch(1);
        LibraryClient client = new LibraryClient();
        client.addListener(new RealtimeListener() {
            @Override
            public void onEvent(RealtimeEvent event) {
            }

            @Override
            public void onDisconnected(IOException cause) {
                disconnectedLatch.countDown();
            }
        });

        LibraryServer restarted = null;
        try {
            client.connect("127.0.0.1", tcpPort);
            assertTrue(client.login("sv001", "123").isOk());

            // Tắt server đột ngột -> listener phải nhận callback onDisconnected
            server.stop();
            assertTrue(disconnectedLatch.await(3, TimeUnit.SECONDS), "Client phải báo onDisconnected khi server tắt");
            assertFalse(client.isConnected());

            // Khởi động lại server cùng cổng -> reconnectAndLogin thành công
            restarted = new LibraryServer(tcpPort, new LibraryService(storage),
                    NetworkTestSupport.freeUdpPort(), "127.0.0.1", "224.0.0.100", 9999);
            restarted.start();
            Response reLogin = client.reconnectAndLogin();
            assertEquals(ResponseStatus.OK, reLogin.getStatus());
            assertTrue(client.isConnected());
            assertEquals(ResponseStatus.OK, client.send(CommandType.PING).getStatus());
        } finally {
            client.close();
            server.stop();
            if (restarted != null) {
                restarted.stop();
            }
        }
    }

    @Test
    void unblockLogsActualLibrarianActor() throws Exception {
        DataStorage storage = new DataStorage(tempDir);
        LibraryService service = new LibraryService(storage);
        service.unblockUser("sv001", "thuthu_b");
        assertTrue(service.getAuditLogs().stream()
                .anyMatch(log -> log.getAction() == AuditAction.UNBLOCK && "thuthu_b".equals(log.getActorUsername())));
    }

    private LibraryServer newServer() throws Exception {
        LibraryService service = new LibraryService(new DataStorage(tempDir));
        return new LibraryServer(NetworkTestSupport.freeTcpPort(), service,
                NetworkTestSupport.freeUdpPort(), "127.0.0.1", "224.0.0.100", 9999);
    }
}
