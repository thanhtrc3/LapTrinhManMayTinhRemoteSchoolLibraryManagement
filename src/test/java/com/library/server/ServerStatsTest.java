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
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class ServerStatsTest {
    @TempDir
    Path tempDir;

    @Test
    void statsReportOnlineClientsPingAndSentBytes() throws Exception {
        LibraryServer server = newServer();
        server.start();
        try (NetworkTestSupport.RawClient first = new NetworkTestSupport.RawClient(server.getTcpPort());
             NetworkTestSupport.RawClient second = new NetworkTestSupport.RawClient(server.getTcpPort())) {
            assertEquals(ResponseStatus.OK, first.send(CommandType.LOGIN,
                    Map.of("username", "sv001", "password", "123")).getStatus());
            assertEquals(ResponseStatus.OK, second.send(CommandType.LOGIN,
                    Map.of("username", "sv002", "password", "123")).getStatus());

            Response stats = first.send(CommandType.GET_SERVER_STATS, Map.of());
            assertEquals(ResponseStatus.OK, stats.getStatus());
            assertTrue(stats.getData() instanceof ServerStats data);
            ServerStats snapshot = (ServerStats) stats.getData();
            assertEquals(2, snapshot.getOnlineClients());
            assertEquals(2, snapshot.getClientAddresses().size());
            assertTrue(snapshot.getClientAddresses().stream().anyMatch(a -> a.contains("127.0.0.1")));
            assertTrue(snapshot.getAvgPingMs() >= 0);

            for (int i = 0; i < 3; i++) {
                assertEquals(ResponseStatus.OK, first.send(CommandType.PING, Map.of()).getStatus());
            }
            Response download = first.send(CommandType.DOWNLOAD_EBOOK, Map.of("bookId", 2));
            assertEquals(ResponseStatus.OK, download.getStatus());

            Response updated = first.send(CommandType.GET_SERVER_STATS, Map.of());
            ServerStats after = (ServerStats) updated.getData();
            assertTrue(after.getTotalBytesSent() > snapshot.getTotalBytesSent());
            assertTrue(after.getAvgPingMs() >= 0);
        } finally {
            server.stop();
        }
    }

    private LibraryServer newServer() throws Exception {
        LibraryService service = new LibraryService(new DataStorage(tempDir));
        return new LibraryServer(NetworkTestSupport.freeTcpPort(), service,
                NetworkTestSupport.freeUdpPort(), "127.0.0.1", "224.0.0.100", 9999);
    }
}
