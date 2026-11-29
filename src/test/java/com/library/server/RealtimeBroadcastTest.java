package com.library.server;

import com.library.common.net.CommandType;
import com.library.common.net.EventType;
import com.library.common.net.RealtimeEvent;
import com.library.common.net.Response;
import com.library.common.net.ResponseStatus;
import com.library.server.net.LibraryServer;
import com.library.server.service.LibraryService;
import com.library.server.storage.DataStorage;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.net.SocketTimeoutException;
import java.nio.file.Path;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class RealtimeBroadcastTest {
    @TempDir
    Path tempDir;

    @Test
    void borrowEventIsBroadcastToOtherClient() throws Exception {
        LibraryServer server = newServer();
        server.start();
        try (NetworkTestSupport.RawClient borrower = new NetworkTestSupport.RawClient(server.getTcpPort());
             NetworkTestSupport.RawClient observer = new NetworkTestSupport.RawClient(server.getTcpPort())) {
            assertEquals(ResponseStatus.OK, borrower.send(CommandType.LOGIN,
                    Map.of("username", "sv001", "password", "123")).getStatus());
            assertEquals(ResponseStatus.OK, observer.send(CommandType.LOGIN,
                    Map.of("username", "sv002", "password", "123")).getStatus());

            Response borrow = borrower.send(CommandType.BORROW, Map.of("bookId", 1, "days", 14));
            assertEquals(ResponseStatus.OK, borrow.getStatus());

            RealtimeEvent event = observer.readEvent(3000);
            assertNotNull(event);
            assertTrue(event.getType() == EventType.BOOKS_CHANGED || event.getType() == EventType.BORROW_CHANGED);
            assertNull(event.getTargetUsername());
        } finally {
            server.stop();
        }
    }

    @Test
    void targetedEventIsSentOnlyToNamedUser() throws Exception {
        LibraryServer server = newServer();
        server.start();
        try (NetworkTestSupport.RawClient sv001 = new NetworkTestSupport.RawClient(server.getTcpPort());
             NetworkTestSupport.RawClient sv002 = new NetworkTestSupport.RawClient(server.getTcpPort())) {
            assertEquals(ResponseStatus.OK, sv001.send(CommandType.LOGIN,
                    Map.of("username", "sv001", "password", "123")).getStatus());
            assertEquals(ResponseStatus.OK, sv002.send(CommandType.LOGIN,
                    Map.of("username", "sv002", "password", "123")).getStatus());

            server.publish(new RealtimeEvent(EventType.RESERVATION_ALERT, "sv002", "Chỉ cho sv002", null));

            RealtimeEvent received = sv002.readEvent(3000);
            assertNotNull(received);
            assertEquals(EventType.RESERVATION_ALERT, received.getType());
            assertEquals("sv002", received.getTargetUsername());
            assertThrows(SocketTimeoutException.class, () -> sv001.readEvent(400));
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
