package com.library.server;

import com.library.common.model.Book;
import com.library.common.model.User;
import com.library.common.net.CommandType;
import com.library.common.net.Request;
import com.library.common.net.Response;
import com.library.common.net.ResponseStatus;
import com.library.server.net.LibraryServer;
import com.library.server.service.LibraryService;
import com.library.server.storage.DataStorage;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class ServerLoginTest {
    @TempDir
    Path tempDir;

    @Test
    void loginPingSearchAndRoleChecks() throws Exception {
        LibraryServer server = newServer();
        server.start();
        try (NetworkTestSupport.RawClient client = new NetworkTestSupport.RawClient(server.getTcpPort())) {
            Response ping = client.send(CommandType.PING, Map.of());
            assertEquals(ResponseStatus.OK, ping.getStatus());
            assertTrue(ping.getData() instanceof Long);

            Response beforeLogin = client.send(CommandType.GET_BOOKS, Map.of());
            assertEquals(ResponseStatus.UNAUTHORIZED, beforeLogin.getStatus());

            Response wrongPassword = client.send(CommandType.LOGIN,
                    Map.of("username", "sv001", "password", "sai"));
            assertEquals(ResponseStatus.UNAUTHORIZED, wrongPassword.getStatus());

            Response login = client.send(CommandType.LOGIN,
                    Map.of("username", "sv001", "password", "123"));
            assertEquals(ResponseStatus.OK, login.getStatus());
            assertTrue(login.getData() instanceof User user && "sv001".equals(user.getUsername()));
            assertEquals(login.getRequestId(), 4L);

            Response books = client.send(CommandType.GET_BOOKS, Map.of("keyword", "lap trinh mag"));
            assertEquals(ResponseStatus.OK, books.getStatus());
            assertTrue(books.getData() instanceof List<?> list && !list.isEmpty());
            assertTrue(((Book) ((List<?>) books.getData()).get(0)).getTitle().contains("Lập trình mạng"));

            Response forbidden = client.send(CommandType.ADD_BOOK, Map.of(
                    "title", "Sách thử", "author", "A", "category", "B", "publishYear", 2026, "copies", 1));
            assertEquals(ResponseStatus.UNAUTHORIZED, forbidden.getStatus());
        } finally {
            server.stop();
        }
    }

    @Test
    void garbageObjectAndInvalidPayloadDoNotKillServer() throws Exception {
        LibraryServer server = newServer();
        server.start();
        try {
            try (NetworkTestSupport.RawClient client = new NetworkTestSupport.RawClient(server.getTcpPort())) {
                assertEquals(ResponseStatus.OK, client.send(CommandType.LOGIN,
                        Map.of("username", "sv001", "password", "123")).getStatus());
                Object garbage = client.sendRaw("đây không phải Request");
                assertTrue(garbage instanceof Response response && response.getStatus() == ResponseStatus.ERROR);

                Request missingKey = new Request(CommandType.BORROW, Map.of("days", 14));
                missingKey.setRequestId(100L);
                client.write(missingKey);
                assertTrue(client.read() instanceof Response response
                        && response.getStatus() == ResponseStatus.ERROR
                        && response.getRequestId() == 100L);

                Request wrongType = new Request(CommandType.LOGIN, Map.of("username", 7, "password", "123"));
                wrongType.setRequestId(101L);
                client.write(wrongType);
                assertTrue(client.read() instanceof Response response
                        && response.getStatus() == ResponseStatus.ERROR
                        && response.getRequestId() == 101L);
            }

            try (NetworkTestSupport.RawClient next = new NetworkTestSupport.RawClient(server.getTcpPort())) {
                Response login = next.send(CommandType.LOGIN,
                        Map.of("username", "admin", "password", "admin123"));
                assertEquals(ResponseStatus.OK, login.getStatus());
                long deadline = System.currentTimeMillis() + 2000L;
                while (server.createStats().getOnlineClients() != 1 && System.currentTimeMillis() < deadline) {
                    Thread.sleep(20L);
                }
                assertEquals(1, server.createStats().getOnlineClients());
            }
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
