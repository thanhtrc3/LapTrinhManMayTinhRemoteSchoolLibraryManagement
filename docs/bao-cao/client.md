# Báo cáo Kỹ thuật Phía Client & Giao diện (Người B)

## 1. Kiến trúc Kết nối & Luồng Request / Response — Realtime

Phía Client gồm 4 lớp mạng trong gói `com.library.client.net` và lớp cấu hình `com.library.client.config.ClientConfig`:

- **`ClientConfig`:** Đọc và ghi tệp `config.properties` (`server.ip`, `server.port`). Khi người dùng để trống hoặc nhập sai cổng, hệ thống tự động quay về địa chỉ mặc định `127.0.0.1:8888`.
- **`LibraryClient` (Kênh TCP Persistent Connection):**
  - Mở `Socket` tới Server và khởi tạo luồng theo đúng thứ tự bắt buộc của giao thức: `new ObjectOutputStream(socket.getOutputStream())` → `flush()` → `new ObjectInputStream(socket.getInputStream())`, triệt tiêu hoàn toàn nguy cơ deadlock header khi hai đầu cùng mở stream.
  - Khởi chạy **1 luồng daemon đọc liên tục (`readerLoop`)** phân loại mọi đối tượng nhận về từ Server:
    1. Nếu là `Response`: Tra cứu `requestId` trong `ConcurrentHashMap<Long, Response> pendingResponses`, lưu kết quả và đánh thức (`notifyAll`) luồng đang chờ trong `send(Request)` (timeout 10 giây).
    2. Nếu là `RealtimeEvent`: Chuyển tiếp tức thì tới danh sách `RealtimeListener` (`CopyOnWriteArrayList`) để cập nhật giao diện theo thời gian thực mà không làm nghẽn luồng `send(Request)`.
  - Hàm tĩnh `testConnection(host, port)` mở kết nối riêng với timeout 2 giây, gửi `PING` và trả về `true/false` cho nút `"Kiểm tra kết nối"`.
- **`UdpDiscoveryClient` (UDP Broadcast cổng `8889`):** Phát gói `"DISCOVER_LIBRARY_SERVER"` tới `255.255.255.255:8889` và `127.0.0.1:8889`, nhận phản hồi `"LIBRARY_SERVER:<IP>"` để tự điền địa chỉ Server trong mạng LAN.
- **`MulticastClientListener` (UDP Multicast `224.0.0.100:9999`):** Luồng daemon mở `MulticastSocket(9999)` với `setReuseAddress(true)` và `joinGroup(224.0.0.100)`, giải mã `MulticastMessage` để bật thông báo loa thư viện trên toàn bộ máy trạm trong `< 1 giây`.

---

## 2. Tại sao bắt buộc dùng `SwingWorker` và `SwingUtilities.invokeLater`?

Java Swing là kiến trúc đơn luồng (**Single-Threaded Event Dispatch Thread — EDT**):
- Nếu gọi trực tiếp `client.send(...)`, `UdpDiscoveryClient.discoverServerIp(...)` hay ghi tệp PDF ngay trên EDT (trong `ActionListener`), toàn bộ giao diện sẽ bị đóng băng (không vẽ lại cửa sổ, không cập nhật được `JProgressBar`) trong suốt thời gian chờ mạng.
- Do đó, **100% thao tác mạng và I/O đĩa** trên `LoginFrame`, `StudentDashboard`, `LibrarianDashboard` đều chạy trong `SwingWorker.doInBackground()`, và chỉ cập nhật `DefaultTableModel` / `JLabel` / `JProgressBar` trong `done()` hoặc `process()`.
- Ngược lại, các sự kiện `RealtimeEvent` và `MulticastMessage` đến từ luồng đọc nền (`readerLoop` / `MulticastClientListener`) luôn được bọc trong `SwingUtilities.invokeLater(...)` để đảm bảo an toàn luồng (thread-safety) cho các component Swing. Khi người dùng đang mở hộp thoại modal (`JOptionPane`, `BookDialog`, `QRCodeDialog`, `JFileChooser`), cờ `pendingRealtimeRefresh` sẽ hoãn việc vẽ lại bảng và tự động đồng bộ ngay khoảnh khắc hộp thoại đóng lại.

---

## 3. Thiết kế Bố cục Giao diện Gom nhóm (Master–Detail, Chuẩn Java Swing)

Giao diện tuân thủ chuẩn Java Swing (Metal Look & Feel), không dùng thư viện ngoài, tận dụng tối đa không gian bằng `JSplitPane`, `BorderLayout`, `GridBagLayout` và `TitledBorder`:

1. **`LoginFrame` & `SettingsDialog`:** Gom gọn thành 2 khối rõ ràng (*1. Tài khoản đăng nhập* và *2. Kết nối Máy chủ* với `Host` và `Port` nằm trên cùng một hàng ngang, kèm 3 nút `Kiểm tra kết nối`, `Tự tìm Server trong LAN`, `Cài đặt`).
2. **`StudentDashboard` (`900x600`):**
   - **Thanh Header tổng quan:** Hiển thị trực tiếp hạn mức mượn (`Đang mượn X/3 cuốn`), số sách quá hạn, số phiếu đặt trước và trạng thái khóa tài khoản.
   - **Tab 1 (`Tra cứu, Quét mã & Gợi ý sách`):** Thanh công cụ hợp nhất (tìm kiếm mờ tự lọc ngay khi gõ phím + quét mã Barcode/QR hoặc đọc tệp `.txt`). Phần thân chia `JSplitPane` ngang: bên trái gồm bảng **Danh mục sách** (trên) và bảng **Gợi ý thông minh cho bạn** (dưới); bên phải là khung **Chi tiết & Thao tác sách đang chọn** tích hợp sẵn ô chọn số ngày mượn (`1–30`), nút `Mượn sách`, `Đặt trước`, `Tải E-Book (PDF)` và thanh tiến trình `JProgressBar` 3 bước.
   - **Tab 2 (`Hồ sơ Mượn trả & Đặt trước của tôi`):** Gộp bảng **Sách đang mượn** (nửa trên — dòng `OVERDUE` tô nền đỏ chữ trắng, hỗ trợ `Gia hạn +7 ngày` tối đa 2 lần và `Trả sách`) cùng bảng **Sách đặt trước & Giữ chỗ 48h** (nửa dưới — dòng còn `< 6h` tô nền vàng, hỗ trợ `Hủy đặt trước`) trên cùng một màn hình.
3. **`LibrarianDashboard` (`1000x650`) + `BookDialog` + `QRCodeDialog`:**
   - **Thanh Header điều hành toàn trường:** Tóm tắt thời gian thực tổng đầu sách, số phiếu đang mượn/quá hạn, số sinh viên bị khóa, số client online, độ trễ ping và tổng KB đã gửi.
   - **Tab 1 (`Kho sách, Bản sao & Mã QR`):** Bố cục Master–Detail: bên trái là bảng danh mục sách kèm ô lọc nhanh và các nút CRUD; bên phải là bảng bản sao vật lý (trên) kết hợp khung **Xem trực tiếp ma trận Mã QR 2D** vẽ bằng `Graphics2D` và chuỗi `qrData` monospace (dưới) + xuất tệp `qr/<copyId>.txt`.
   - **Tab 2 (`Lưu thông: Mượn trả & Đặt trước`):** Nửa trên quản lý toàn bộ phiếu mượn (lọc theo MSSV, lọc chỉ quá hạn, nút `Thu hồi (Trả)`); nửa dưới hiển thị bảng **Hàng đợi Đặt trước toàn trường (FIFO 48h)**.
   - **Tab 3 (`Sinh viên, Xử phạt & Nhật ký Audit`):** Nửa trên quản lý sinh viên (lọc nhanh, `Thêm sinh viên`, `Đặt lại mật khẩu`, `Mở khóa vi phạm` 3-Strike); nửa dưới là bảng **Audit Log** (mới nhất trên cùng, có bộ lọc theo loại hành động).
   - **Tab 4 (`Đài phát thanh & Giám sát Server`):** Chia 2 cột cân đối: cột trái phát thông báo toàn trường kèm 3 nút mẫu điền nhanh và lịch sử phát trong phiên; cột phải hiển thị danh sách Client online (`IP:port`) tự động làm mới mỗi 2 giây.
