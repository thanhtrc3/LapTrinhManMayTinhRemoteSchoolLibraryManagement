package com.library.server;

import com.library.common.net.CommandType;
import com.library.common.net.Response;
import com.library.common.net.ResponseStatus;
import com.library.server.net.LibraryServer;
import com.library.server.service.LibraryService;
import com.library.server.storage.DataStorage;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

class ConcurrentBorrowNetworkTest {
    @TempDir
    Path tempDir;

    @Test
    void tenRealTcpClientsRaceForLastCopyThreeTimes() throws Exception {
        for (int round = 1; round <= 3; round++) {
            Path roundDir = tempDir.resolve("round-" + round);
            Files.createDirectories(roundDir);
            NetworkTestSupport.keepSingleCopy(roundDir, 1);

            LibraryServer server = new LibraryServer(NetworkTestSupport.freeTcpPort(),
                    new LibraryService(new DataStorage(roundDir)), NetworkTestSupport.freeUdpPort(),
                    "127.0.0.1", "224.0.0.100", 9999);
            server.start();
            ExecutorService clients = Executors.newFixedThreadPool(10);
            CountDownLatch ready = new CountDownLatch(10);
            CountDownLatch start = new CountDownLatch(1);
            CountDownLatch done = new CountDownLatch(10);
            ConcurrentLinkedQueue<Response> results = new ConcurrentLinkedQueue<>();
            ConcurrentLinkedQueue<String> errors = new ConcurrentLinkedQueue<>();
            int port = server.getTcpPort();

            try {
                for (int i = 0; i < 10; i++) {
                    final int index = i;
                    clients.execute(() -> {
                        try (NetworkTestSupport.RawClient client = new NetworkTestSupport.RawClient(port)) {
                            Response login = client.send(CommandType.LOGIN,
                                    Map.of("username", "sv00" + (index % 3 + 1), "password", "123"));
                            if (login.getStatus() != ResponseStatus.OK) {
                                errors.add("login failed: " + login.getMessage());
                            }
                            ready.countDown();
                            if (!start.await(10, TimeUnit.SECONDS)) {
                                errors.add("start latch timeout");
                                return;
                            }
                            results.add(client.send(CommandType.BORROW, Map.of("bookId", 1, "days", 14)));
                        } catch (Exception e) {
                            errors.add(index + ": " + e);
                        } finally {
                            done.countDown();
                        }
                    });
                }

                assertTrue(ready.await(10, TimeUnit.SECONDS), "round " + round + ": clients not ready");
                start.countDown();
                assertTrue(done.await(20, TimeUnit.SECONDS), "round " + round + ": client hung");
                assertTrue(errors.isEmpty(), "round " + round + ": " + errors);
                assertEquals(10, results.size(), "round " + round + ": thiếu response");
                assertEquals(1, results.stream().filter(r -> r.getStatus() == ResponseStatus.OK).count(),
                        "round " + round + ": phải đúng 1 OK");
                assertEquals(9, results.stream().filter(r -> r.getStatus() == ResponseStatus.OUT_OF_STOCK).count(),
                        "round " + round + ": phải đúng 9 OUT_OF_STOCK");
                assertTrue(server.isRunning(), "round " + round + ": server phải tiếp tục chạy");
            } finally {
                clients.shutdownNow();
                server.stop();
            }
        }
    }
}
