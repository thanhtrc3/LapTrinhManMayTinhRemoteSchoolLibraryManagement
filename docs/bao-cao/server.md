# Báo cáo phía Server / Mạng (Người A)

## 1. Kiến trúc

Server gồm bốn thành phần chạy cùng tiến trình `com.library.server.ServerMain`:

- `LibraryServer` (gói `com.library.server.net`): `ServerSocket` TCP cổng `8888` mặc định, `acceptLoop` giao từng kết nối cho `Executors.newFixedThreadPool(50)`. Mỗi socket được phục vụ bởi một `ClientHandler` duy nhất trong suốt phiên làm việc (persistent connection).
- `UdpDiscoveryServer`: `DatagramSocket(8889)`, thread riêng (daemon), nhận `DISCOVER_LIBRARY_SERVER` và trả `LIBRARY_SERVER:<IP>` về đúng `address:port` nguồn của gói tin. `stop()` đóng socket và join thread.
- `MulticastAnnouncementService`: `MulticastSocket`, TTL = `1`, gửi `MulticastMessage` tới `224.0.0.100:9999` cho lệnh `ANNOUNCE` và cho sự kiện realtime phát broadcast.
- `ScheduledExecutorService` (2 thread): `expireReservations()` và `checkOverdue()` mỗi phút; thêm một lịch `checkOverdue()` đúng 00:00 hàng ngày. Mọi exception trong task đều được bắt và log để scheduler không chết.

`SessionRegistry` giữ `CopyOnWriteArrayList<ClientHandler>` và ánh xạ `username -> handler`. Khi client ngắt kết nối, `ClientHandler.cleanup()` luôn gỡ khỏi registry, đóng `ois`/`oos`/`socket` trong `finally`.

## 2. Giao thức & Realtime

Luồng stream được tạo theo thứ tự bắt buộc: `new ObjectOutputStream(socket.getOutputStream())` → `flush()` → `new ObjectInputStream(socket.getInputStream())`, tránh deadlock khi cả hai đầu cùng mở stream. Trước **mỗi** `writeObject` (Response hoặc RealtimeEvent), handler gọi `oos.reset()` rồi `flush()`, và đồng bộ trên chính đối tượng `oos` để response và event không xen vào nhau. `Response.requestId` luôn được sao chép từ `Request`, kể cả ca lỗi.

`LibraryServer` implements `EventPublisher`. `publish(event)`: `targetUsername == null` → gửi cho mọi handler; có target → chỉ gửi cho user đó. Handler lỗi trong lúc broadcast bị đóng và gỡ registry, không làm chết các client khác. Sự kiện target không bị đẩy ra multicast để tránh lộ thông tin cá nhân.

`ClientHandler` dispatch toàn bộ `CommandType` theo bảng lệnh trong `docs/ke-hoach-chia-viec-3-tuan.md`, gọi `LibraryService`, trả `LibraryException.status` cho client và trả `ERROR` cho payload thiếu/sai kiểu hoặc object lạ. `GET_USERS`, `ADD_USER`, `RESET_PASSWORD` được dispatch và nằm trong nhóm chỉ `LIBRARIAN`. `DOWNLOAD_EBOOK` trả `byte[]` do `LibraryService.getEbook(bookId, siteLocal)` đọc từ đĩa; `siteLocal = isSiteLocalAddress() || isLoopbackAddress()` (xử lý riêng localhost).

**Quyết định đã chốt:** `PING` là ngoại lệ duy nhất được phép trước `LOGIN` để nút "Kiểm tra kết nối" của client hoạt động; mọi lệnh khác trước `LOGIN` trả `UNAUTHORIZED`. `GET_BOOKS` vì thế phải đăng nhập trước. Không có mã client trong nhánh làm việc này để đối chiếu trực tiếp; server tuân theo hợp đồng mục 2.3 của kế hoạch chung.

## 3. Đồng thời, khóa & thống kê

Khóa hạt mịn nằm ở `LibraryService` (`ConcurrentHashMap<Integer, ReentrantLock> bookLocks`, khóa theo `bookId`, `try/finally unlock`), phía server không thêm khóa toàn cục mới và không sửa file của người C. Test `ConcurrentBorrowNetworkTest` dùng 10 client TCP thật + `CountDownLatch`, lặp 3 vòng: mỗi vòng đúng 1 `OK` và 9 `OUT_OF_STOCK`, không client nào treo.

`ServerStatsTracker` lưu 10 mẫu ping gần nhất trong `ArrayDeque` và cộng dồn `totalBytesSent` cho mỗi `Response` cùng `byte[]` ebook. `GET_SERVER_STATS` trả `onlineClients`, `clientAddresses` ("IP:port"), `avgPingMs`, `totalBytesSent`.

## 4. Log thực tế từ lần chạy `mvnw.cmd test`

```text
[A3] UDP discovery listening on 59335, advertised=127.0.0.1:8888
[A8] scheduler started: expireReservations/checkOverdue every 1m, overdue at 00:00 (in 31196296ms)
[A2] TCP server listening on 56422 with fixed thread pool 50
[A2] client connected: /127.0.0.1:56427
[A12] client disconnected: /127.0.0.1:56426
[A12] cleanup connection /127.0.0.1:56426
[A3] discovery reply -> /127.0.0.1:59360
[A2] server stopped
```

## 5. Phạm vi kiểm chứng

Đã có test JUnit cho login/ping/role, UDP discovery, ebook stream, realtime broadcast (both targeted và broadcast), multicast, stats, scheduler và concurrent borrow. Chưa có file `src/main/java/com/library/client/**` trong nhánh này nên không thể chạy luồng UI/Swing thật; các bước cần test thủ công với client B được liệt kê trong báo cáo cuối phiên.
