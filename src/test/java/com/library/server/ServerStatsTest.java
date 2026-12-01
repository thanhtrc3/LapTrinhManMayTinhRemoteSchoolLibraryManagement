package com.library.server;

import com.library.common.net.CommandType;
import com.library.common.net.Response;
import com.library.common.net.ResponseStatus;
import com.library.common.net.ServerStats;
import com.library.server.net.LibraryServer;
import com.library.server.service.LibraryService;
import com.library.server.storage.DataStorage;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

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

    private LibraryServer newServer() throws Exception {
        LibraryService service = new LibraryService(new DataStorage(tempDir));
        return new LibraryServer(NetworkTestSupport.freeTcpPort(), service,
                NetworkTestSupport.freeUdpPort(), "127.0.0.1", "224.0.0.100", 9999);
    }
}
