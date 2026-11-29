package com.library.server;

import com.library.common.model.Book;
import com.library.common.model.BorrowRecord;
import com.library.common.net.CommandType;
import com.library.common.net.Response;
import com.library.common.net.ResponseStatus;
import com.library.server.net.LibraryServer;
import com.library.server.service.LibraryService;
import com.library.server.storage.DataStorage;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class CommandDispatchTest {
    @TempDir
    Path tempDir;

    @Test
    void everyCommandTypeIsHandledByServerContract() throws Exception {
        LibraryServer server = newServer();
        server.start();
        try (NetworkTestSupport.RawClient admin = new NetworkTestSupport.RawClient(server.getTcpPort());
             NetworkTestSupport.RawClient student = new NetworkTestSupport.RawClient(server.getTcpPort())) {
            assertOk(admin.send(CommandType.LOGIN, Map.of("username", "admin", "password", "admin123")));
            assertOk(admin.send(CommandType.PING, Map.of()));
            assertOk(admin.send(CommandType.GET_USERS, Map.of()));
            assertOk(admin.send(CommandType.ADD_USER, Map.of(
                    "username", "sv010", "password", "123", "fullName", "Test User", "email", "sv010@test.com")));
            assertOk(admin.send(CommandType.RESET_PASSWORD, Map.of("username", "sv010", "password", "456")));
            assertOk(admin.send(CommandType.GET_AUDIT_LOGS, Map.of()));
            assertOk(admin.send(CommandType.GET_BLOCKED_USERS, Map.of()));
            assertOk(admin.send(CommandType.UNBLOCK_USER, Map.of("username", "sv001")));

            var addedBook = admin.send(CommandType.ADD_BOOK, Map.of(
                    "title", "Sách kiểm tra dispatch", "author", "A", "category", "Test",
                    "publishYear", 2026, "copies", 1));
            assertOk(addedBook);
            int bookId = ((Book) addedBook.getData()).getId();
            assertOk(admin.send(CommandType.UPDATE_BOOK, Map.of("bookId", bookId, "title", "Sách đã đổi")));
            assertOk(admin.send(CommandType.GET_COPIES, Map.of("bookId", bookId)));
            assertOk(admin.send(CommandType.QUICK_SCAN, Map.of("barcode", "BK" + String.format("%02d", bookId) + "-C01")));
            assertOk(admin.send(CommandType.ADD_COPY, Map.of("bookId", bookId)));
            assertOk(admin.send(CommandType.REMOVE_COPY, Map.of("copyId", String.format("BK%02d-C02", bookId))));
            assertOk(admin.send(CommandType.DELETE_BOOK, Map.of("bookId", bookId)));
            assertOk(admin.send(CommandType.ANNOUNCE, Map.of("title", "Test", "content", "Dispatch announce")));
            assertOk(admin.send(CommandType.GET_ALL_BORROWS, Map.of()));
            assertOk(admin.send(CommandType.GET_ALL_RESERVATIONS, Map.of()));
            assertOk(admin.send(CommandType.GET_SERVER_STATS, Map.of()));

            assertOk(student.send(CommandType.LOGIN, Map.of("username", "sv001", "password", "123")));
            assertOk(student.send(CommandType.GET_BOOKS, Map.of()));
            assertOk(student.send(CommandType.GET_RECOMMENDATIONS, Map.of()));
            assertOk(student.send(CommandType.RECORD_SEARCH, Map.of("keyword", "mang", "category", "Mạng máy tính")));
            var borrowed = student.send(CommandType.BORROW, Map.of("bookId", 1, "days", 14));
            assertOk(borrowed);
            BorrowRecord record = (BorrowRecord) borrowed.getData();
            assertOk(student.send(CommandType.GET_MY_BORROWS, Map.of()));
            assertOk(student.send(CommandType.RENEW, Map.of("borrowRecordId", record.getId())));
            assertOk(student.send(CommandType.RETURN, Map.of("copyId", record.getCopyId())));
            assertOk(student.send(CommandType.GET_MY_RESERVATIONS, Map.of()));
            assertEquals(ResponseStatus.ERROR,
                    student.send(CommandType.RESERVE, Map.of("bookId", 1)).getStatus());
            assertEquals(ResponseStatus.NOT_FOUND,
                    student.send(CommandType.CANCEL_RESERVATION, Map.of("reservationId", 999999L)).getStatus());
            assertOk(student.send(CommandType.DOWNLOAD_EBOOK, Map.of("bookId", 1)));
            assertOk(student.send(CommandType.LOGOUT, Map.of()));
            assertEquals(ResponseStatus.UNAUTHORIZED,
                    student.send(CommandType.GET_BOOKS, Map.of()).getStatus());
        } finally {
            server.stop();
        }
    }

    private static void assertOk(Response response) {
        assertEquals(ResponseStatus.OK, response.getStatus(), response.getMessage());
    }

    private LibraryServer newServer() throws Exception {
        LibraryService service = new LibraryService(new DataStorage(tempDir));
        return new LibraryServer(NetworkTestSupport.freeTcpPort(), service,
                NetworkTestSupport.freeUdpPort(), "127.0.0.1", "224.0.0.100", 9999);
    }
}
