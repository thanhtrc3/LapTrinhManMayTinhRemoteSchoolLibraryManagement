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

import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class EbookStreamTest {
    @TempDir
    Path tempDir;

    @Test
    void downloadEbookOverTcpCountsBytesAndUsesFullForLoopback() throws Exception {
        LibraryService service = new LibraryService(new DataStorage(tempDir));
        LibraryServer server = newServer(service);
        server.start();
        try (NetworkTestSupport.RawClient client = new NetworkTestSupport.RawClient(server.getTcpPort())) {
            assertEquals(ResponseStatus.OK,
                    client.send(CommandType.LOGIN, Map.of("username", "sv001", "password", "123")).getStatus());

            Response before = client.send(CommandType.GET_SERVER_STATS, Map.of());
            long bytesBefore = ((ServerStats) before.getData()).getTotalBytesSent();

            Response download = client.send(CommandType.DOWNLOAD_EBOOK, Map.of("bookId", 1));
            assertEquals(ResponseStatus.OK, download.getStatus());
            assertTrue(download.getData() instanceof byte[] bytes && bytes.length > 0);
            byte[] received = (byte[]) download.getData();
            assertEquals("%PDF-1.4", new String(Arrays.copyOf(received, 8), StandardCharsets.ISO_8859_1));
            assertArrayEquals(service.getEbook(1, true), received);

            Response after = client.send(CommandType.GET_SERVER_STATS, Map.of());
            long bytesAfter = ((ServerStats) after.getData()).getTotalBytesSent();
            assertTrue(bytesAfter > bytesBefore, "totalBytesSent phải tăng sau khi tải ebook");
        } finally {
            server.stop();
        }
    }

    private LibraryServer newServer(LibraryService service) throws Exception {
        return new LibraryServer(NetworkTestSupport.freeTcpPort(), service,
                NetworkTestSupport.freeUdpPort(), "127.0.0.1", "224.0.0.100", 9999);
    }
}
