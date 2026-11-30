package com.library.server;

import com.library.common.model.AuditAction;
import com.library.common.model.AuditLog;
import com.library.common.model.Book;
import com.library.common.model.BookCopy;
import com.library.common.model.BorrowRecord;
import com.library.common.model.BorrowStatus;
import com.library.common.model.CopyStatus;
import com.library.common.model.Role;
import com.library.common.model.User;
import com.library.common.net.CommandType;
import com.library.common.net.Request;
import com.library.common.net.Response;
import com.library.common.net.ResponseStatus;
import com.library.server.net.LibraryServer;
import com.library.server.service.LibraryException;
import com.library.server.service.LibraryService;
import com.library.server.storage.DataStorage;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.io.ObjectInputStream;
import java.io.ObjectOutputStream;
import java.net.InetAddress;
import java.net.Socket;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BooleanSupplier;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.*;

class AdvancedQaVerificationTest {

    @TempDir
    Path tempDir;

    @Test
    void concurrentQuotaRequestsNeverExceedThree() throws Exception {
        LibraryService service = new LibraryService(new DataStorage(tempDir));
        int threadCount = 8;
        ExecutorService executor = Executors.newFixedThreadPool(threadCount);
        CountDownLatch start = new CountDownLatch(1);
        CountDownLatch done = new CountDownLatch(threadCount);
        AtomicInteger success = new AtomicInteger();
        AtomicInteger quotaRejected = new AtomicInteger();
        AtomicInteger unexpected = new AtomicInteger();

        for (int i = 0; i < threadCount; i++) {
            int bookId = i % 5 + 1;
            executor.submit(() -> {
                try {
                    start.await();
                    service.borrowBook("sv001", bookId, 14);
                    success.incrementAndGet();
                } catch (LibraryException e) {
                    if (e.getStatus() == ResponseStatus.QUOTA_EXCEEDED) {
                        quotaRejected.incrementAndGet();
                    } else {
                        unexpected.incrementAndGet();
                    }
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    unexpected.incrementAndGet();
                } finally {
                    done.countDown();
                }
            });
        }

        start.countDown();
        assertTrue(done.await(10, TimeUnit.SECONDS));
        executor.shutdown();

        assertEquals(3, success.get());
        assertEquals(5, quotaRejected.get());
        assertEquals(0, unexpected.get());
        assertEquals(3, service.getBorrowsByStudent("sv001").size());
    }

    @Test
    void concurrentBorrowReturnKeepsCopyAndBookCountsConsistent() throws Exception {
        LibraryService service = new LibraryService(new DataStorage(tempDir));
        List<BorrowRecord> initial = new ArrayList<>();
        initial.add(service.borrowBook("sv001", 1, 14));
        initial.add(service.borrowBook("sv002", 1, 14));
        initial.add(service.borrowBook("sv003", 1, 14));
        for (int i = 4; i <= 6; i++) {
            service.addUser("sv00" + i, "123", "SV " + i, "sv00" + i + "@test.com", Role.STUDENT);
        }

        ExecutorService executor = Executors.newFixedThreadPool(6);
        CountDownLatch start = new CountDownLatch(1);
        CountDownLatch done = new CountDownLatch(6);
        AtomicInteger unexpected = new AtomicInteger();

        for (BorrowRecord record : initial) {
            executor.submit(() -> {
                try {
                    start.await();
                    service.returnBook(record.getStudentId(), record.getCopyId());
                } catch (Exception e) {
                    unexpected.incrementAndGet();
                } finally {
                    done.countDown();
                }
            });
        }
        for (int i = 4; i <= 6; i++) {
            String student = "sv00" + i;
            executor.submit(() -> {
                try {
                    start.await();
                    service.borrowBook(student, 1, 14);
                } catch (LibraryException e) {
                    if (e.getStatus() != ResponseStatus.OUT_OF_STOCK) {
                        unexpected.incrementAndGet();
                    }
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    unexpected.incrementAndGet();
                } finally {
                    done.countDown();
                }
            });
        }

        start.countDown();
        assertTrue(done.await(10, TimeUnit.SECONDS));
        executor.shutdown();
        assertEquals(0, unexpected.get());

        List<BookCopy> copies = service.getCopies(1);
        Set<String> activeCopyIds = service.getAllBorrows().stream()
                .filter(b -> b.getStatus() == BorrowStatus.BORROWING || b.getStatus() == BorrowStatus.OVERDUE)
                .map(BorrowRecord::getCopyId)
                .collect(Collectors.toSet());
        long available = copies.stream().filter(c -> c.getStatus() == CopyStatus.AVAILABLE).count();

        assertEquals(3, copies.size());
        assertEquals(activeCopyIds.size(), activeCopyIds.stream().distinct().count());
        assertEquals(3 - activeCopyIds.size(), available);
        assertEquals((int) available, service.getStorage().loadBooks().stream()
                .filter(b -> b.getId() == 1)
                .findFirst()
                .orElseThrow()
                .getAvailableCopies());
    }

    @Test
    void overdueScanMarksStatusOnlyWithoutAddingStrike() throws Exception {
        LibraryService service = new LibraryService(new DataStorage(tempDir));
        BorrowRecord record = service.borrowBook("sv001", 1, 14);
        List<BorrowRecord> borrows = service.getStorage().loadBorrows();
        borrows.stream()
                .filter(b -> b.getId() == record.getId())
                .findFirst()
                .orElseThrow()
                .setDueDate(LocalDate.now().minusDays(1));
        service.getStorage().saveBorrows(borrows);

        service.checkOverdue();

        BorrowRecord updated = service.getAllBorrows().stream()
                .filter(b -> b.getId() == record.getId())
                .findFirst()
                .orElseThrow();
        assertEquals(BorrowStatus.OVERDUE, updated.getStatus());
        assertEquals(0, service.authenticate("sv001", "123").getViolationCount());
        assertTrue(service.getAuditLogs().stream()
                .noneMatch(a -> a.getAction() == AuditAction.OVERDUE_STRIKE));
    }

    @Test
    void threeStrikesUnblockThenBorrowSucceeds() throws Exception {
        LibraryService service = new LibraryService(new DataStorage(tempDir));
        for (int i = 0; i < 3; i++) {
            BorrowRecord record = service.borrowBook("sv001", 1, 14);
            List<BorrowRecord> borrows = service.getStorage().loadBorrows();
            borrows.stream()
                    .filter(b -> b.getId() == record.getId())
                    .findFirst()
                    .orElseThrow()
                    .setDueDate(LocalDate.now().minusDays(2));
            service.getStorage().saveBorrows(borrows);
            service.returnBook("sv001", record.getCopyId());
        }

        User blocked = service.authenticate("sv001", "123");
        assertTrue(blocked.isBlocked());
        assertEquals(3, blocked.getViolationCount());
        LibraryException denied = assertThrows(LibraryException.class,
                () -> service.borrowBook("sv001", 2, 14));
        assertEquals(ResponseStatus.BLOCKED, denied.getStatus());

        service.unblockUser("sv001");
        BorrowRecord afterUnblock = service.borrowBook("sv001", 2, 14);
        assertNotNull(afterUnblock);
        assertEquals("sv001", afterUnblock.getStudentId());
        assertFalse(service.authenticate("sv001", "123").isBlocked());
    }

    @Test
    void restartWithSameStoragePreservesBorrowsAndReturnWorks() throws Exception {
        DataStorage storage = new DataStorage(tempDir);
        LibraryService first = new LibraryService(storage);
        BorrowRecord record = first.borrowBook("sv001", 1, 14);

        LibraryService restarted = new LibraryService(new DataStorage(tempDir));
        assertEquals(1, restarted.getAllBorrows().stream()
                .filter(b -> b.getId() == record.getId())
                .count());
        assertEquals(2, restarted.getStorage().loadBooks().stream()
                .filter(b -> b.getId() == 1)
                .findFirst()
                .orElseThrow()
                .getAvailableCopies());

        restarted.returnBook("sv001", record.getCopyId());
        assertEquals(3, restarted.getStorage().loadBooks().stream()
                .filter(b -> b.getId() == 1)
                .findFirst()
                .orElseThrow()
                .getAvailableCopies());
    }

    @Test
    void abruptDisconnectRemovesRegisteredSession() throws Exception {
        DataStorage storage = new DataStorage(tempDir);
        LibraryService service = new LibraryService(storage);
        LibraryServer server = new LibraryServer(NetworkTestSupport.freeTcpPort(), service,
                NetworkTestSupport.freeUdpPort(), "127.0.0.1", "224.0.0.100", 9999);
        server.start();
        try {
            AbruptClient client = new AbruptClient(server.getTcpPort());
            Response login = client.send(CommandType.LOGIN,
                    Map.of("username", "sv001", "password", "123"));
            assertEquals(ResponseStatus.OK, login.getStatus());
            assertEquals(1, server.getRegistry().size());
            assertTrue(server.getRegistry().getSessions().containsKey("sv001"));

            client.closeWithoutLogout();
            awaitCondition(() -> server.getRegistry().size() == 0
                    && server.getRegistry().getSessions().isEmpty(), 3000);
        } finally {
            server.stop();
        }
    }

    @Test
    void studentCannotUseExplicitLibrarianCommands() throws Exception {
        LibraryService service = new LibraryService(new DataStorage(tempDir));
        LibraryServer server = new LibraryServer(NetworkTestSupport.freeTcpPort(), service,
                NetworkTestSupport.freeUdpPort(), "127.0.0.1", "224.0.0.100", 9999);
        server.start();
        try (NetworkTestSupport.RawClient client = new NetworkTestSupport.RawClient(server.getTcpPort())) {
            assertEquals(ResponseStatus.OK, client.send(CommandType.LOGIN,
                    Map.of("username", "sv001", "password", "123")).getStatus());
            assertEquals(ResponseStatus.UNAUTHORIZED, client.send(CommandType.GET_AUDIT_LOGS, Map.of()).getStatus());
            assertEquals(ResponseStatus.UNAUTHORIZED, client.send(CommandType.GET_USERS, Map.of()).getStatus());
            assertEquals(ResponseStatus.UNAUTHORIZED, client.send(CommandType.UNBLOCK_USER,
                    Map.of("username", "sv001")).getStatus());
            assertEquals(ResponseStatus.UNAUTHORIZED, client.send(CommandType.ADD_BOOK,
                    Map.of("title", "X", "author", "Y", "category", "Z", "publishYear", 2026, "copies", 1)).getStatus());
            assertEquals(ResponseStatus.UNAUTHORIZED, client.send(CommandType.ANNOUNCE,
                    Map.of("title", "X", "content", "Y")).getStatus());
        } finally {
            server.stop();
        }
    }

    @Test
    void malformedEmailIsStoredAsIs() throws Exception {
        LibraryService service = new LibraryService(new DataStorage(tempDir));
        User created = service.addUser("qa_bad_email", "123", "QA Bad Email", "not-an-email", Role.STUDENT);
        assertEquals("not-an-email", created.getEmail());
        assertTrue(service.getUsers().stream().anyMatch(u -> u.getUsername().equals("qa_bad_email")));
    }

    @Test
    void sameTitleCannotBeBorrowedTwiceAndThreeDifferentTitlesAreAllowed() throws Exception {
        LibraryService service = new LibraryService(new DataStorage(tempDir));

        BorrowRecord first = service.borrowBook("sv001", 1, 14);
        assertEquals(1, service.getBorrowsByStudent("sv001").size());

        int availableBeforeDuplicate = countAvailableCopies(service, 1);
        List<String> copyIdsBeforeDuplicate = service.getCopies(1).stream()
                .map(BookCopy::getCopyId).collect(Collectors.toList());

        LibraryException duplicate = assertThrows(LibraryException.class,
                () -> service.borrowBook("sv001", 1, 14));
        assertEquals(ResponseStatus.ERROR, duplicate.getStatus());
        assertTrue(duplicate.getMessage().contains("không thể mượn trùng đầu sách"));
        assertEquals(1, service.getBorrowsByStudent("sv001").size());
        assertEquals(copyIdsBeforeDuplicate, service.getCopies(1).stream()
                .map(BookCopy::getCopyId).collect(Collectors.toList()));
        assertEquals(3, service.getCopies(1).size());
        assertEquals(availableBeforeDuplicate, countAvailableCopies(service, 1));
        assertEquals(availableBeforeDuplicate, availableCopies(service, 1));

        List<BorrowRecord> records = new ArrayList<>();
        records.add(first);
        for (int bookId = 2; bookId <= 3; bookId++) {
            records.add(service.borrowBook("sv001", bookId, 14));
        }
        assertEquals(3, records.stream().map(BorrowRecord::getBookId).distinct().count());
        assertEquals(Set.of(1, 2, 3), records.stream()
                .map(BorrowRecord::getBookId).collect(Collectors.toSet()));
        assertEquals(3, service.getBorrowsByStudent("sv001").size());

        int availableBeforeQuota = countAvailableCopies(service, 4);
        LibraryException denied = assertThrows(LibraryException.class,
                () -> service.borrowBook("sv001", 4, 14));
        assertEquals(ResponseStatus.QUOTA_EXCEEDED, denied.getStatus());
        assertEquals(availableBeforeQuota, countAvailableCopies(service, 4));
        assertEquals(availableBeforeQuota, availableCopies(service, 4));
    }

    private static int countAvailableCopies(LibraryService service, int bookId) {
        return (int) service.getCopies(bookId).stream()
                .filter(c -> c.getStatus() == CopyStatus.AVAILABLE).count();
    }

    private static int availableCopies(LibraryService service, int bookId) {
        return service.getStorage().loadBooks().stream()
                .filter(b -> b.getId() == bookId)
                .findFirst()
                .orElseThrow()
                .getAvailableCopies();
    }

    @Test
    void recommendationsChangeAfterSearchHistory() throws Exception {
        LibraryService service = new LibraryService(new DataStorage(tempDir));
        int before = service.getRecommendations("sv001").get(0).getId();
        for (int i = 0; i < 3; i++) {
            service.recordSearch("sv001", "cau truc du lieu", "Cấu trúc dữ liệu");
        }
        int after = service.getRecommendations("sv001").get(0).getId();
        assertNotEquals(before, after);
        assertEquals(2, after);
    }

    @Test
    void ebookDownloadAuditActorIsSystem() throws Exception {
        LibraryService service = new LibraryService(new DataStorage(tempDir));
        byte[] bytes = service.getEbook(1, true);
        assertNotNull(bytes);
        assertTrue(bytes.length > 0);
        AuditLog download = service.getAuditLogs().stream()
                .filter(a -> a.getAction() == AuditAction.EBOOK_DOWNLOAD)
                .findFirst()
                .orElseThrow();
        assertEquals("Hệ thống", download.getActorUsername());
    }

    private static void awaitCondition(BooleanSupplier condition, long timeoutMs) throws InterruptedException {
        long deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(timeoutMs);
        while (!condition.getAsBoolean() && System.nanoTime() < deadline) {
            Thread.sleep(20);
        }
        assertTrue(condition.getAsBoolean());
    }

    private static final class AbruptClient implements AutoCloseable {
        private final Socket socket;
        private final ObjectOutputStream out;
        private final ObjectInputStream in;
        private long requestId;

        AbruptClient(int port) throws IOException {
            socket = new Socket(InetAddress.getLoopbackAddress(), port);
            socket.setSoLinger(true, 0);
            socket.setSoTimeout(5000);
            out = new ObjectOutputStream(socket.getOutputStream());
            out.flush();
            in = new ObjectInputStream(socket.getInputStream());
        }

        Response send(CommandType command, Map<String, Object> payload) throws Exception {
            Request request = new Request(command, payload);
            request.setRequestId(++requestId);
            synchronized (out) {
                out.reset();
                out.writeObject(request);
                out.flush();
            }
            Object received = in.readObject();
            assertTrue(received instanceof Response);
            return (Response) received;
        }

        void closeWithoutLogout() throws IOException {
            socket.close();
        }

        @Override
        public void close() throws IOException {
            socket.close();
        }
    }
}
