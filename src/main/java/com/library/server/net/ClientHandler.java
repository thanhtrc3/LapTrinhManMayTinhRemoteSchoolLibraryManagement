package com.library.server.net;

import com.library.common.model.Role;
import com.library.common.model.User;
import com.library.common.net.CommandType;
import com.library.common.net.RealtimeEvent;
import com.library.common.net.Request;
import com.library.common.net.Response;
import com.library.common.net.ResponseStatus;
import com.library.common.net.ServerStats;
import com.library.server.service.LibraryException;
import com.library.server.service.LibraryService;

import java.io.Closeable;
import java.io.EOFException;
import java.io.IOException;
import java.io.ObjectInputStream;
import java.io.ObjectOutputStream;
import java.net.Socket;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;

public class ClientHandler implements Runnable {
    private final Socket socket;
    private final LibraryServer server;
    private final LibraryService service;
    private final SessionRegistry registry;
    private final String clientAddress;

    private ObjectOutputStream oos;
    private ObjectInputStream ois;
    private volatile String username;
    private volatile User sessionUser;
    private volatile boolean running = true;
    private final AtomicBoolean closed = new AtomicBoolean(false);

    public ClientHandler(Socket socket, LibraryServer server, LibraryService service, SessionRegistry registry) {
        this.socket = socket;
        this.server = server;
        this.service = service;
        this.registry = registry;
        this.clientAddress = socket.getRemoteSocketAddress() == null
                ? "unknown"
                : socket.getRemoteSocketAddress().toString();
    }

    @Override
    public void run() {
        try {
            socket.setTcpNoDelay(true);
            oos = new ObjectOutputStream(socket.getOutputStream());
            oos.flush();
            ois = new ObjectInputStream(socket.getInputStream());
            registry.register(this);
            System.out.println("[A2] client connected: " + clientAddress);

            while (running) {
                Object incoming;
                try {
                    incoming = ois.readObject();
                } catch (ClassNotFoundException e) {
                    send(new Response(0L, ResponseStatus.ERROR, "Đối tượng yêu cầu không hợp lệ", null));
                    continue;
                }
                if (!(incoming instanceof Request request)) {
                    send(new Response(0L, ResponseStatus.ERROR, "Gói tin không phải Request", null));
                    continue;
                }
                handleRequest(request);
            }
        } catch (EOFException e) {
            System.out.println("[A12] client disconnected: " + clientAddress);
        } catch (IOException e) {
            if (running) {
                System.out.println("[A12] socket error from " + clientAddress + ": " + e.getMessage());
            }
        } finally {
            cleanup();
        }
    }

    public String getUsername() {
        return username;
    }

    public User getSessionUser() {
        return sessionUser;
    }

    public String getClientAddress() {
        return clientAddress;
    }

    public boolean isRunning() {
        return running;
    }

    public void sendEvent(RealtimeEvent event) {
        if (event == null || oos == null || !running) {
            return;
        }
        try {
            writeObject(event);
            server.addBytesSent(ServerStatsTracker.serializedSize(event));
        } catch (IOException e) {
            System.out.println("[A5] bỏ client lỗi khi broadcast " + clientAddress + ": " + e.getMessage());
            cleanup();
        }
    }

    public void close() {
        cleanup();
    }

    private void handleRequest(Request request) throws IOException {
        CommandType command = request.getCommand();
        long requestId = request.getRequestId();
        long startedAt = System.nanoTime();
        try {
            if (command == null) {
                throw new LibraryException(ResponseStatus.ERROR, "Thiếu command");
            }
            Response response = dispatch(request);
            response.setRequestId(requestId);
            send(response);
            if (command == CommandType.PING) {
                server.recordPingSample((System.nanoTime() - startedAt) / 1_000_000L);
            }
        } catch (LibraryException e) {
            send(new Response(requestId, e.getStatus(), e.getMessage(), null));
        } catch (IOException e) {
            throw e;
        } catch (Exception e) {
            System.out.println("[A4] lỗi xử lý " + command + ": " + e.getMessage());
            send(new Response(requestId, ResponseStatus.ERROR, "Lỗi xử lý yêu cầu: " + e.getMessage(), null));
        }
    }

    private Response dispatch(Request request) throws LibraryException, IOException {
        CommandType command = request.getCommand();
        Map<String, Object> payload = request.getPayload() == null ? Map.of() : request.getPayload();

        if (command == CommandType.LOGIN) {
            String user = requireString(payload, "username");
            String password = requireString(payload, "password");
            User authenticated = service.authenticate(user, password);
            username = authenticated.getUsername();
            sessionUser = authenticated;
            registry.login(username, this);
            return ok("Đăng nhập thành công", authenticated);
        }

        if (command == CommandType.PING) {
            return ok("PONG", System.currentTimeMillis());
        }

        if (command == CommandType.FORGOT_PASSWORD) {
            String targetUser = requireString(payload, "username");
            String roleStr = requireString(payload, "role");
            Role role;
            try {
                role = Role.valueOf(roleStr.toUpperCase());
            } catch (IllegalArgumentException e) {
                throw new LibraryException(ResponseStatus.ERROR, "Vai trò không hợp lệ: " + roleStr);
            }
            String replyMsg = service.requestPasswordReset(targetUser, role);
            return ok(replyMsg, null);
        }

        if (username == null) {
            throw new LibraryException(ResponseStatus.UNAUTHORIZED, "Vui lòng đăng nhập trước khi gửi lệnh này");
        }

        if (command == CommandType.LOGOUT) {
            registry.logout(this);
            username = null;
            sessionUser = null;
            return ok("Đã đăng xuất", null);
        }

        return switch (command) {
            case GET_BOOKS -> ok("Danh sách sách", service.searchBooks(
                    optionalString(payload, "keyword"),
                    optionalString(payload, "category"),
                    optionalBoolean(payload, "onlyAvailable", false)));
            case GET_COPIES -> ok("Danh sách bản sao", service.getCopies(requireInt(payload, "bookId")));
            case GET_RECOMMENDATIONS -> ok("Sách gợi ý", service.getRecommendations(username));
            case RECORD_SEARCH -> {
                service.recordSearch(username, optionalString(payload, "keyword"), optionalString(payload, "category"));
                yield ok("Đã ghi nhận tìm kiếm", null);
            }
            case BORROW -> {
                requireStudent();
                yield ok("Mượn sách thành công", service.borrowBook(
                        username, requireInt(payload, "bookId"), optionalInt(payload, "days", 14)));
            }
            case RETURN -> ok("Trả sách thành công", service.returnBook(username, requireString(payload, "copyId")));
            case RENEW -> {
                requireStudent();
                yield ok("Gia hạn thành công", service.renewBook(username, requireLong(payload, "borrowRecordId")));
            }
            case RESERVE -> {
                requireStudent();
                yield ok("Đặt trước thành công", service.reserveBook(username, requireInt(payload, "bookId")));
            }
            case CANCEL_RESERVATION -> {
                requireStudent();
                service.cancelReservation(username, requireLong(payload, "reservationId"));
                yield ok("Đã hủy đặt trước", null);
            }
            case GET_MY_BORROWS -> ok("Phiếu mượn của tôi", service.getBorrowsByStudent(username));
            case GET_MY_RESERVATIONS -> ok("Phiếu đặt trước của tôi", service.getReservationsByStudent(username));
            case GET_ALL_BORROWS -> {
                requireLibrarian();
                yield ok("Tất cả phiếu mượn", service.getAllBorrows());
            }
            case GET_ALL_RESERVATIONS -> {
                requireLibrarian();
                yield ok("Tất cả phiếu đặt trước", service.getAllReservations());
            }
            case DOWNLOAD_EBOOK -> {
                int bookId = requireInt(payload, "bookId");
                boolean siteLocal = socket.getInetAddress().isSiteLocalAddress()
                        || socket.getInetAddress().isLoopbackAddress();
                byte[] bytes = service.getEbook(bookId, siteLocal, username);
                if (bytes == null || bytes.length == 0) {
                    throw new LibraryException(ResponseStatus.NOT_FOUND, "Không tìm thấy tệp E-Book cho sách ID: " + bookId);
                }
                yield ok(siteLocal ? "E-Book bản đầy đủ" : "E-Book bản xem trước", bytes);
            }
            case GET_AUDIT_LOGS -> {
                requireLibrarian();
                yield ok("Nhật ký hệ thống", service.getAuditLogs());
            }
            case GET_BLOCKED_USERS -> {
                requireLibrarian();
                yield ok("Danh sách tài khoản bị khóa", service.getBlockedUsers());
            }
            case UNBLOCK_USER -> {
                requireLibrarian();
                yield ok("Đã mở khóa", service.unblockUser(requireString(payload, "username"), username));
            }
            case ADD_BOOK -> {
                requireLibrarian();
                yield ok("Đã thêm sách", service.addBook(
                        requireString(payload, "title"),
                        requireString(payload, "author"),
                        requireString(payload, "category"),
                        requireInt(payload, "publishYear"),
                        requireInt(payload, "copies")));
            }
            case UPDATE_BOOK -> {
                requireLibrarian();
                yield ok("Đã cập nhật sách", service.updateBook(
                        requireInt(payload, "bookId"),
                        optionalString(payload, "title"),
                        optionalString(payload, "author"),
                        optionalString(payload, "category"),
                        optionalInt(payload, "publishYear", 0)));
            }
            case DELETE_BOOK -> {
                requireLibrarian();
                service.deleteBook(requireInt(payload, "bookId"));
                yield ok("Đã xóa sách", null);
            }
            case ADD_COPY -> {
                requireLibrarian();
                yield ok("Đã thêm bản sao", service.addCopy(requireInt(payload, "bookId")));
            }
            case REMOVE_COPY -> {
                requireLibrarian();
                service.removeCopy(requireString(payload, "copyId"));
                yield ok("Đã xóa bản sao", null);
            }
            case ANNOUNCE -> {
                requireLibrarian();
                server.announce(requireString(payload, "title"), requireString(payload, "content"));
                yield ok("Đã phát thông báo", null);
            }
            case GET_SERVER_STATS -> {
                requireLibrarian();
                yield ok("Thống kê máy chủ", server.createStats());
            }
            case QUICK_SCAN -> {
                String barcode = requireString(payload, "barcode");
                var copy = service.getCopyByBarcode(barcode);
                if (copy == null) {
                    throw new LibraryException(ResponseStatus.NOT_FOUND, "Không tìm thấy bản sao với mã: " + barcode);
                }
                yield ok("Kết quả quét mã", copy);
            }
            case GET_USERS -> {
                requireLibrarian();
                yield ok("Danh sách người dùng", service.getUsers());
            }
            case ADD_USER -> {
                requireLibrarian();
                String email = optionalString(payload, "email");
                yield ok("Đã thêm người dùng", service.addUser(
                        requireString(payload, "username"),
                        requireString(payload, "password"),
                        requireString(payload, "fullName"),
                        email != null ? email : ""));
            }
            case RESET_PASSWORD -> {
                requireLibrarian();
                yield ok("Đã đặt lại mật khẩu", service.resetPassword(
                        requireString(payload, "username"), requireString(payload, "password")));
            }
            case CHANGE_PASSWORD -> {
                User updated = service.changePassword(
                        username,
                        requireString(payload, "oldPassword"),
                        requireString(payload, "newPassword"));
                sessionUser = updated;
                yield ok("Đổi mật khẩu thành công", null);
            }
            default -> throw new LibraryException(ResponseStatus.ERROR, "Lệnh chưa được hỗ trợ: " + command);
        };
    }

    private void requireLibrarian() throws LibraryException {
        if (sessionUser == null || sessionUser.getRole() != Role.LIBRARIAN) {
            throw new LibraryException(ResponseStatus.UNAUTHORIZED, "Chỉ thủ thư được phép thực hiện lệnh này");
        }
    }

    private void requireStudent() throws LibraryException {
        if (sessionUser == null || sessionUser.getRole() != Role.STUDENT) {
            throw new LibraryException(ResponseStatus.UNAUTHORIZED, "Chỉ sinh viên được phép thực hiện lệnh này");
        }
    }

    private void send(Response response) throws IOException {
        writeObject(response);
        Object data = response.getData();
        long bytes = data instanceof byte[] array
                ? array.length + ServerStatsTracker.serializedSize(new Response(response.getStatus(), response.getMessage(), null))
                : ServerStatsTracker.serializedSize(response);
        server.addBytesSent(bytes);
    }

    private void writeObject(Object value) throws IOException {
        synchronized (oos) {
            oos.reset();
            oos.writeObject(value);
            oos.flush();
        }
    }

    private static Response ok(String message, Object data) {
        return new Response(ResponseStatus.OK, message, data);
    }

    private static String requireString(Map<String, Object> payload, String key) throws LibraryException {
        Object value = payload.get(key);
        if (!(value instanceof String text) || text.isBlank()) {
            throw new LibraryException(ResponseStatus.ERROR, "Thiếu hoặc sai kiểu tham số: " + key);
        }
        return text.trim();
    }

    private static String optionalString(Map<String, Object> payload, String key) throws LibraryException {
        Object value = payload.get(key);
        if (value == null) {
            return null;
        }
        if (!(value instanceof String text)) {
            throw new LibraryException(ResponseStatus.ERROR, "Sai kiểu tham số: " + key);
        }
        return text.isBlank() ? null : text.trim();
    }

    private static int requireInt(Map<String, Object> payload, String key) throws LibraryException {
        Object value = payload.get(key);
        if (!(value instanceof Number number)) {
            throw new LibraryException(ResponseStatus.ERROR, "Thiếu hoặc sai kiểu tham số: " + key);
        }
        return number.intValue();
    }

    private static int optionalInt(Map<String, Object> payload, String key, int fallback) throws LibraryException {
        return payload.get(key) == null ? fallback : requireInt(payload, key);
    }

    private static long requireLong(Map<String, Object> payload, String key) throws LibraryException {
        Object value = payload.get(key);
        if (!(value instanceof Number number)) {
            throw new LibraryException(ResponseStatus.ERROR, "Thiếu hoặc sai kiểu tham số: " + key);
        }
        return number.longValue();
    }

    private static boolean optionalBoolean(Map<String, Object> payload, String key, boolean fallback) throws LibraryException {
        Object value = payload.get(key);
        if (value == null) {
            return fallback;
        }
        if (!(value instanceof Boolean flag)) {
            throw new LibraryException(ResponseStatus.ERROR, "Sai kiểu tham số: " + key);
        }
        return flag;
    }

    private void cleanup() {
        if (!closed.compareAndSet(false, true)) {
            return;
        }
        running = false;
        server.onHandlerDisconnected(this);
        closeQuietly(ois);
        closeQuietly(oos);
        closeQuietly(socket);
    }

    private static void closeQuietly(Closeable closeable) {
        if (closeable == null) {
            return;
        }
        try {
            closeable.close();
        } catch (IOException ignored) {
        }
    }
}
