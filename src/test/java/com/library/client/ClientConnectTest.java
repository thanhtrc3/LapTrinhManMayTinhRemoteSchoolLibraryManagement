package com.library.client;

import com.library.client.config.ClientConfig;
import com.library.client.net.LibraryClient;
import com.library.client.net.UdpDiscoveryClient;
import com.library.common.model.*;
import com.library.common.net.CommandType;
import com.library.common.net.EventType;
import com.library.common.net.RealtimeEvent;
import com.library.common.net.Request;
import com.library.common.net.Response;
import com.library.common.net.ResponseStatus;
import com.library.server.service.LibraryException;
import com.library.server.service.LibraryService;
import com.library.server.storage.DataStorage;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.io.ObjectInputStream;
import java.io.ObjectOutputStream;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;

public class ClientConnectTest {

    @TempDir
    Path tempDir;

    private MockLibraryServer mockServer;
    private LibraryService libraryService;

    @BeforeEach
    void setUp() throws IOException {
        DataStorage storage = new DataStorage(tempDir.resolve("data"));
        libraryService = new LibraryService(storage);
        mockServer = new MockLibraryServer(libraryService);
        libraryService.setPublisher(mockServer::broadcastEvent);
        mockServer.start();
    }

    @AfterEach
    void tearDown() {
        if (mockServer != null) {
            mockServer.stop();
        }
    }

    @Test
    void testClientConfigDefaultsAndSaveLoad() throws IOException {
        Path cfgFile = tempDir.resolve("config.properties");
        ClientConfig cfg = new ClientConfig(cfgFile);
        assertEquals("127.0.0.1", cfg.getHost());
        assertEquals(8888, cfg.getPort());

        cfg.save("192.168.1.25", "9090");
        ClientConfig reloaded = new ClientConfig(cfgFile);
        assertEquals("192.168.1.25", reloaded.getHost());
        assertEquals(9090, reloaded.getPort());

        // Xóa trống -> quay về mặc định 127.0.0.1:8888
        reloaded.save("   ", "");
        ClientConfig afterBlank = new ClientConfig(cfgFile);
        assertEquals("127.0.0.1", afterBlank.getHost());
        assertEquals(8888, afterBlank.getPort());

        assertEquals(8888, ClientConfig.resolvePort("abc"));
        assertEquals(8888, ClientConfig.resolvePort("99999"));
    }

    @Test
    void testLoginReturnsOkAndUnauthorized() throws IOException {
        try (LibraryClient client = new LibraryClient()) {
            client.connect("127.0.0.1", mockServer.getPort());
            assertTrue(client.isConnected());

            Response ok = client.login("sv001", "123");
            assertEquals(ResponseStatus.OK, ok.getStatus());
            assertTrue(ok.isOk());
            assertTrue(ok.getData() instanceof User);
            assertEquals("sv001", ((User) ok.getData()).getUsername());

            Response bad = client.login("sv001", "wrong");
            assertEquals(ResponseStatus.UNAUTHORIZED, bad.getStatus());
            assertFalse(bad.isOk());
        }
    }

    @Test
    void testConnectionPingTrueWhenUpAndFalseWhenDown() {
        int port = mockServer.getPort();
        assertTrue(LibraryClient.testConnection("127.0.0.1", port));

        mockServer.stop();
        long startMs = System.currentTimeMillis();
        assertFalse(LibraryClient.testConnection("127.0.0.1", port));
        long elapsedMs = System.currentTimeMillis() - startMs;
        assertTrue(elapsedMs < 3000, "Ping khi server tắt phải trả kết quả nhanh trong ~2s");
    }

    @Test
    void testRealtimeEventDispatchedAlongsideResponse() throws Exception {
        CountDownLatch eventLatch = new CountDownLatch(1);
        AtomicReference<RealtimeEvent> received = new AtomicReference<>();

        try (LibraryClient client = new LibraryClient()) {
            client.addListener(ev -> {
                if (ev.getType() == EventType.BOOKS_CHANGED) {
                    received.set(ev);
                    eventLatch.countDown();
                }
            });
            client.connect("127.0.0.1", mockServer.getPort());
            assertTrue(client.login("sv001", "123").isOk());

            // Mượn sách sẽ kích hoạt RealtimeEvent BOOKS_CHANGED song song với Response
            Response resp = client.send(CommandType.BORROW, Map.of("bookId", 1, "days", 14));
            assertEquals(ResponseStatus.OK, resp.getStatus());
            assertTrue(eventLatch.await(2, TimeUnit.SECONDS), "Phải nhận được RealtimeEvent qua listener");
            assertNotNull(received.get());
            assertEquals(EventType.BOOKS_CHANGED, received.get().getType());
        }
    }

    @Test
    void testUdpDiscoveryFindsMockServer() throws Exception {
        try (DatagramSocket udpServer = new DatagramSocket(0)) {
            int udpPort = udpServer.getLocalPort();
            Thread responder = new Thread(() -> {
                try {
                    byte[] buf = new byte[128];
                    DatagramPacket req = new DatagramPacket(buf, buf.length);
                    udpServer.receive(req);
                    String msg = new String(req.getData(), req.getOffset(), req.getLength(), StandardCharsets.UTF_8).trim();
                    if (UdpDiscoveryClient.DISCOVERY_REQUEST.equals(msg)) {
                        byte[] reply = (UdpDiscoveryClient.DISCOVERY_PREFIX + "192.168.1.50").getBytes(StandardCharsets.UTF_8);
                        DatagramPacket resp = new DatagramPacket(reply, reply.length, req.getAddress(), req.getPort());
                        udpServer.send(resp);
                    }
                } catch (IOException ignored) {
                }
            }, "mock-udp-discovery");
            responder.setDaemon(true);
            responder.start();

            String discoveredIp = UdpDiscoveryClient.discoverServerIp(udpPort, 1500);
            assertEquals("192.168.1.50", discoveredIp);
        }
    }

    @Test
    @SuppressWarnings("unchecked")
    void testCatalogSearchBorrowAndOutOfStockReserveFlow() throws Exception {
        try (LibraryClient client = new LibraryClient()) {
            client.connect("127.0.0.1", mockServer.getPort());
            assertTrue(client.login("sv001", "123").isOk());

            // 1. Gõ "lap trinh" ra sách Lập trình mạng máy tính (3 bản sao)
            Map<String, Object> searchPayload = new HashMap<>();
            searchPayload.put("keyword", "lap trinh");
            searchPayload.put("category", null);
            searchPayload.put("onlyAvailable", false);
            Response searchResp = client.send(CommandType.GET_BOOKS, searchPayload);
            assertTrue(searchResp.isOk());
            List<Book> found = (List<Book>) searchResp.getData();
            assertFalse(found.isEmpty());
            Book netBook = found.stream().filter(b -> b.getId() == 1).findFirst().orElseThrow();
            assertEquals(3, netBook.getAvailableCopies());

            // 2. Mượn 1 cuốn (14 ngày) -> số "Còn" giảm từ 3 xuống 2
            Response borrowResp = client.send(CommandType.BORROW, Map.of("bookId", 1, "days", 14));
            assertTrue(borrowResp.isOk());
            assertTrue(borrowResp.getData() instanceof BorrowRecord);

            Response afterBorrowResp = client.send(CommandType.GET_BOOKS, searchPayload);
            Book afterBorrow = ((List<Book>) afterBorrowResp.getData()).stream()
                    .filter(b -> b.getId() == 1).findFirst().orElseThrow();
            assertEquals(2, afterBorrow.getAvailableCopies());

            // 3. Hai sinh viên khác mượn nốt 2 bản còn lại -> kho về 0
            libraryService.borrowBook("sv002", 1, 14);
            libraryService.borrowBook("sv003", 1, 14);

            // 4. Sinh viên thứ 4 bấm Mượn -> nhận OUT_OF_STOCK, sau đó bấm Đặt trước -> OK
            libraryService.addUser("sv004", "123", "Sinh viên 4", "sv4@student.edu.vn");
            assertTrue(client.login("sv004", "123").isOk());

            Response outOfStockResp = client.send(CommandType.BORROW, Map.of("bookId", 1, "days", 14));
            assertEquals(ResponseStatus.OUT_OF_STOCK, outOfStockResp.getStatus());

            Response reserveResp = client.send(CommandType.RESERVE, Map.of("bookId", 1));
            assertEquals(ResponseStatus.OK, reserveResp.getStatus());
            assertTrue(reserveResp.getData() instanceof ReservationRecord);
        }
    }

    @Test
    @SuppressWarnings("unchecked")
    void testBorrowRenewReturnAndCancelReservationFlow() throws Exception {
        try (LibraryClient client = new LibraryClient()) {
            client.connect("127.0.0.1", mockServer.getPort());
            assertTrue(client.login("sv001", "123").isOk());

            // 1. Mượn sách -> xuất hiện ở GET_MY_BORROWS với trạng thái BORROWING
            Response borrowResp = client.send(CommandType.BORROW, Map.of("bookId", 1, "days", 14));
            assertTrue(borrowResp.isOk());
            BorrowRecord borrowed = (BorrowRecord) borrowResp.getData();
            LocalDate initialDue = borrowed.getDueDate();

            Response myBorrowsResp = client.send(CommandType.GET_MY_BORROWS);
            List<BorrowRecord> activeBorrows = ((List<BorrowRecord>) myBorrowsResp.getData()).stream()
                    .filter(b -> b.getStatus() != BorrowStatus.RETURNED)
                    .toList();
            assertEquals(1, activeBorrows.size());

            // 2. Gia hạn (+7 ngày) 2 lần thành công, lần 3 bị từ chối kèm message từ server
            Response renew1 = client.send(CommandType.RENEW, Map.of("borrowRecordId", borrowed.getId()));
            assertTrue(renew1.isOk());
            assertEquals(initialDue.plusDays(7), ((BorrowRecord) renew1.getData()).getDueDate());

            Response renew2 = client.send(CommandType.RENEW, Map.of("borrowRecordId", borrowed.getId()));
            assertTrue(renew2.isOk());
            assertEquals(2, ((BorrowRecord) renew2.getData()).getRenewCount());

            Response renew3 = client.send(CommandType.RENEW, Map.of("borrowRecordId", borrowed.getId()));
            assertFalse(renew3.isOk());
            assertTrue(renew3.getMessage().contains("tối đa"));

            // 3. Trả sách -> biến mất khỏi danh sách đang mượn của Tab 2
            Response returnResp = client.send(CommandType.RETURN, Map.of("copyId", borrowed.getCopyId()));
            assertTrue(returnResp.isOk());

            Response afterReturnResp = client.send(CommandType.GET_MY_BORROWS);
            List<BorrowRecord> activeAfterReturn = ((List<BorrowRecord>) afterReturnResp.getData()).stream()
                    .filter(b -> b.getStatus() != BorrowStatus.RETURNED)
                    .toList();
            assertTrue(activeAfterReturn.isEmpty(), "Trả xong sách phải biến mất khỏi danh sách đang mượn ở Tab 2");

            // 4. Đặt trước khi hết sách và Hủy đặt trước ở Tab 3
            libraryService.borrowBook("sv001", 2, 14);
            libraryService.borrowBook("sv002", 2, 14);
            libraryService.borrowBook("sv003", 2, 14);

            libraryService.addUser("sv004", "123", "Sinh viên 4", "sv4@student.edu.vn");
            assertTrue(client.login("sv004", "123").isOk());
            Response resResp = client.send(CommandType.RESERVE, Map.of("bookId", 2));
            assertTrue(resResp.isOk());
            ReservationRecord resRecord = (ReservationRecord) resResp.getData();

            Response cancelResp = client.send(CommandType.CANCEL_RESERVATION, Map.of("reservationId", resRecord.getId()));
            assertTrue(cancelResp.isOk());
            Response myResAfterCancel = client.send(CommandType.GET_MY_RESERVATIONS);
            ReservationRecord reloaded = ((List<ReservationRecord>) myResAfterCancel.getData()).get(0);
            assertEquals(ReservationStatus.CANCELLED, reloaded.getStatus());
        }
    }

    @Test
    @SuppressWarnings("unchecked")
    void testTwoClientsRealtimeSyncAndRecommendations() throws Exception {
        CountDownLatch client2BooksChangedLatch = new CountDownLatch(1);

        try (LibraryClient client1 = new LibraryClient();
             LibraryClient client2 = new LibraryClient()) {

            client1.connect("127.0.0.1", mockServer.getPort());
            client2.connect("127.0.0.1", mockServer.getPort());

            assertTrue(client1.login("sv001", "123").isOk());
            assertTrue(client2.login("sv002", "123").isOk());

            client2.addListener(ev -> {
                if (ev.getType() == EventType.BOOKS_CHANGED) {
                    client2BooksChangedLatch.countDown();
                }
            });

            // Client 1 mượn sách 1 -> Client 2 nhận sự kiện BOOKS_CHANGED trong < 1s mà không cần bấm gì
            Response borrowResp = client1.send(CommandType.BORROW, Map.of("bookId", 1, "days", 14));
            assertTrue(borrowResp.isOk());
            assertTrue(client2BooksChangedLatch.await(1, TimeUnit.SECONDS),
                    "Client 2 phải nhận được sự kiện BOOKS_CHANGED trong vòng 1 giây khi Client 1 mượn sách");

            // Client 2 tải lại danh sách sách thấy số lượng sách 1 đã giảm từ 3 xuống 2
            Map<String, Object> searchAll = new HashMap<>();
            searchAll.put("keyword", null);
            searchAll.put("category", null);
            searchAll.put("onlyAvailable", false);
            Response booksOnClient2 = client2.send(CommandType.GET_BOOKS, searchAll);
            Book book1OnClient2 = ((List<Book>) booksOnClient2.getData()).stream()
                    .filter(b -> b.getId() == 1).findFirst().orElseThrow();
            assertEquals(2, book1OnClient2.getAvailableCopies());

            // Kiểm tra Tab 4 Gợi ý (GET_RECOMMENDATIONS) sau khi tìm kiếm thể loại "Toán học"
            client1.send(CommandType.RECORD_SEARCH, Map.of("keyword", "toan", "category", "Toán học"));
            client1.send(CommandType.RECORD_SEARCH, Map.of("keyword", "roi rac", "category", "Toán học"));
            Response recResp = client1.send(CommandType.GET_RECOMMENDATIONS);
            assertTrue(recResp.isOk());
            List<Book> recs = (List<Book>) recResp.getData();
            assertFalse(recs.isEmpty());
            assertEquals("Toán học", recs.get(0).getCategory());
        }
    }

    /**
     * Server TCP giả lập nối với LibraryService thật và hỗ trợ Realtime Broadcast cho nhiều Client.
     */
    private static class MockLibraryServer {
        private final ServerSocket serverSocket;
        private final LibraryService service;
        private final CopyOnWriteArrayList<ClientSession> sessions = new CopyOnWriteArrayList<>();
        private volatile boolean running = true;

        MockLibraryServer(LibraryService service) throws IOException {
            this.serverSocket = new ServerSocket(0);
            this.service = service;
        }

        int getPort() {
            return serverSocket.getLocalPort();
        }

        void start() {
            Thread acceptThread = new Thread(() -> {
                while (running) {
                    try {
                        Socket clientSocket = serverSocket.accept();
                        Thread handler = new Thread(() -> handle(clientSocket), "mock-handler");
                        handler.setDaemon(true);
                        handler.start();
                    } catch (IOException ignored) {
                        break;
                    }
                }
            }, "mock-server-accept");
            acceptThread.setDaemon(true);
            acceptThread.start();
        }

        void broadcastEvent(RealtimeEvent event) {
            for (ClientSession session : sessions) {
                String target = event.getTargetUsername();
                if (target != null && !target.isBlank()) {
                    if (session.user == null || !target.equalsIgnoreCase(session.user.getUsername())) {
                        continue;
                    }
                }
                session.sendObject(event);
            }
        }

        private void handle(Socket socket) {
            ClientSession session = null;
            try (Socket s = socket) {
                ObjectOutputStream oos = new ObjectOutputStream(s.getOutputStream());
                oos.flush();
                ObjectInputStream ois = new ObjectInputStream(s.getInputStream());

                session = new ClientSession(oos);
                sessions.add(session);

                while (running) {
                    Object obj = ois.readObject();
                    if (!(obj instanceof Request req)) {
                        continue;
                    }
                    Response resp;
                    try {
                        Map<String, Object> p = req.getPayload();
                        switch (req.getCommand()) {
                            case PING -> resp = new Response(req.getRequestId(), ResponseStatus.OK, "PONG", System.currentTimeMillis());
                            case LOGIN -> {
                                String u = (String) p.get("username");
                                String pw = (String) p.get("password");
                                session.user = service.authenticate(u, pw);
                                resp = new Response(req.getRequestId(), ResponseStatus.OK, "Đăng nhập thành công", session.user);
                            }
                            case GET_BOOKS -> {
                                String kw = (String) p.get("keyword");
                                String cat = (String) p.get("category");
                                boolean avail = Boolean.TRUE.equals(p.get("onlyAvailable"));
                                resp = new Response(req.getRequestId(), ResponseStatus.OK, "OK",
                                        service.searchBooks(kw, cat, avail));
                            }
                            case RECORD_SEARCH -> {
                                if (session.user != null) {
                                    service.recordSearch(session.user.getUsername(), (String) p.get("keyword"), (String) p.get("category"));
                                }
                                resp = new Response(req.getRequestId(), ResponseStatus.OK, "OK", null);
                            }
                            case GET_RECOMMENDATIONS -> {
                                String username = session.user != null ? session.user.getUsername() : null;
                                resp = new Response(req.getRequestId(), ResponseStatus.OK, "OK",
                                        service.getRecommendations(username));
                            }
                            case BORROW -> {
                                int bookId = ((Number) p.get("bookId")).intValue();
                                int days = p.get("days") instanceof Number n ? n.intValue() : 14;
                                BorrowRecord rec = service.borrowBook(session.user.getUsername(), bookId, days);
                                resp = new Response(req.getRequestId(), ResponseStatus.OK, "Mượn sách thành công", rec);
                            }
                            case RETURN -> {
                                String copyId = (String) p.get("copyId");
                                BorrowRecord rec = service.returnBook(session.user.getUsername(), copyId);
                                resp = new Response(req.getRequestId(), ResponseStatus.OK, "Trả sách thành công", rec);
                            }
                            case RENEW -> {
                                long borrowRecordId = ((Number) p.get("borrowRecordId")).longValue();
                                BorrowRecord rec = service.renewBook(session.user.getUsername(), borrowRecordId);
                                resp = new Response(req.getRequestId(), ResponseStatus.OK, "Gia hạn (+7 ngày) thành công", rec);
                            }
                            case RESERVE -> {
                                int bookId = ((Number) p.get("bookId")).intValue();
                                ReservationRecord rec = service.reserveBook(session.user.getUsername(), bookId);
                                resp = new Response(req.getRequestId(), ResponseStatus.OK, "Đặt trước sách thành công", rec);
                            }
                            case CANCEL_RESERVATION -> {
                                long reservationId = ((Number) p.get("reservationId")).longValue();
                                service.cancelReservation(session.user.getUsername(), reservationId);
                                resp = new Response(req.getRequestId(), ResponseStatus.OK, "Đã hủy đặt trước", null);
                            }
                            case GET_MY_BORROWS -> resp = new Response(req.getRequestId(), ResponseStatus.OK, "OK",
                                    service.getBorrowsByStudent(session.user.getUsername()));
                            case GET_MY_RESERVATIONS -> resp = new Response(req.getRequestId(), ResponseStatus.OK, "OK",
                                    service.getReservationsByStudent(session.user.getUsername()));
                            default -> resp = new Response(req.getRequestId(), ResponseStatus.ERROR, "Chưa hỗ trợ", null);
                        }
                    } catch (LibraryException ex) {
                        resp = new Response(req.getRequestId(), ex.getStatus(), ex.getMessage(), null);
                    }
                    session.sendObject(resp);
                }
            } catch (Exception ignored) {
            } finally {
                if (session != null) {
                    sessions.remove(session);
                }
            }
        }

        void stop() {
            running = false;
            try {
                serverSocket.close();
            } catch (IOException ignored) {
            }
        }

        private static class ClientSession {
            final ObjectOutputStream oos;
            volatile User user;

            ClientSession(ObjectOutputStream oos) {
                this.oos = oos;
            }

            void sendObject(Object obj) {
                synchronized (oos) {
                    try {
                        oos.reset();
                        oos.writeObject(obj);
                        oos.flush();
                    } catch (IOException ignored) {
                    }
                }
            }
        }
    }
}
