package com.library.server;

import com.library.client.net.LibraryClient;
import com.library.client.net.RealtimeListener;
import com.library.common.model.AuditAction;
import com.library.common.model.Role;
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

import java.nio.file.Path;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;

class PasswordRecoveryAndChangeTest {
    @TempDir
    Path tempDir;

    @Test
    void changePasswordRequiresLoginAndUpdatesReconnectCredentials() throws Exception {
        LibraryServer server = newServer();
        server.start();
        try (LibraryClient client = new LibraryClient()) {
            client.connect("127.0.0.1", server.getTcpPort());

            Response beforeLogin = client.send(CommandType.CHANGE_PASSWORD,
                    Map.of("oldPassword", "123", "newPassword", "new123"));
            assertEquals(ResponseStatus.UNAUTHORIZED, beforeLogin.getStatus());

            assertEquals(ResponseStatus.OK, client.login("sv001", "123").getStatus());

            Response wrongOld = client.changePassword("sai", "new123");
            assertEquals(ResponseStatus.UNAUTHORIZED, wrongOld.getStatus());

            Response changed = client.changePassword("123", "sv001_new");
            assertEquals(ResponseStatus.OK, changed.getStatus());

            // Đóng kết nối và kiểm tra reconnectAndLogin() tự dùng mật khẩu mới
            Response reconnected = client.reconnectAndLogin();
            assertEquals(ResponseStatus.OK, reconnected.getStatus());

            // Mật khẩu cũ không còn đăng nhập được
            try (LibraryClient probe = new LibraryClient()) {
                probe.connect("127.0.0.1", server.getTcpPort());
                assertEquals(ResponseStatus.UNAUTHORIZED, probe.login("sv001", "123").getStatus());
                assertEquals(ResponseStatus.OK, probe.login("sv001", "sv001_new").getStatus());
            }
        } finally {
            server.stop();
        }
    }

    @Test
    void librarianCanChangeOwnPasswordAndForgotPasswordNotifiesLibrarian() throws Exception {
        LibraryServer server = newServer();
        server.start();
        try (LibraryClient librarian = new LibraryClient()) {
            librarian.connect("127.0.0.1", server.getTcpPort());
            assertEquals(ResponseStatus.OK, librarian.login("admin", "admin123").getStatus());

            assertEquals(ResponseStatus.OK, librarian.changePassword("admin123", "lib_new_99").getStatus());
            assertEquals(ResponseStatus.OK, librarian.reconnectAndLogin().getStatus());

            CountDownLatch refreshLatch = new CountDownLatch(1);
            AtomicReference<RealtimeEvent> popupAnnouncement = new AtomicReference<>();
            librarian.addListener(new RealtimeListener() {
                @Override
                public void onEvent(RealtimeEvent event) {
                    if (event.getType() == EventType.ANNOUNCEMENT) {
                        popupAnnouncement.set(event);
                    }
                    if (event.getType() == EventType.BORROW_CHANGED && event.getMessage() != null
                            && event.getMessage().contains("sv002")) {
                        refreshLatch.countDown();
                    }
                }
            });

            // Sai vai trò -> NOT_FOUND
            Response wrongRole = LibraryClient.requestPasswordReset("127.0.0.1", server.getTcpPort(), "sv002", Role.LIBRARIAN);
            assertEquals(ResponseStatus.NOT_FOUND, wrongRole.getStatus());

            // Đúng MSSV + vai trò Sinh viên -> OK + ghi AuditLog + chỉ đồng bộ ngầm (không bật popup ANNOUNCEMENT)
            Response okStudent = LibraryClient.requestPasswordReset("127.0.0.1", server.getTcpPort(), "sv002", Role.STUDENT);
            assertEquals(ResponseStatus.OK, okStudent.getStatus());
            assertTrue(okStudent.getMessage().contains("Thủ thư"));
            assertTrue(refreshLatch.await(3, TimeUnit.SECONDS), "Thủ thư phải nhận sự kiện đồng bộ ngầm Tab 3");
            assertNull(popupAnnouncement.get(), "Không được bắn popup ANNOUNCEMENT làm gián đoạn Thủ thư");

            // Đúng tài khoản + vai trò Thủ thư -> OK
            Response okLib = LibraryClient.requestPasswordReset("127.0.0.1", server.getTcpPort(), "admin", Role.LIBRARIAN);
            assertEquals(ResponseStatus.OK, okLib.getStatus());
            assertTrue(okLib.getMessage().contains("Quản trị viên"));

            long resetAuditCount = server.getService().getAuditLogs().stream()
                    .filter(a -> a.getAction() == AuditAction.PASSWORD_RESET_REQUEST)
                    .count();
            assertEquals(2, resetAuditCount);
        } finally {
            server.stop();
        }
    }

    private LibraryServer newServer() throws Exception {
        LibraryService service = new LibraryService(new DataStorage(tempDir));
        return new LibraryServer(0, service, 0, "127.0.0.1", "224.0.0.100", 0);
    }
}
