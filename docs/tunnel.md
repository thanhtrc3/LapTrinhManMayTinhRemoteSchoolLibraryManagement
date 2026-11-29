# Kết nối Server qua TCP Tunnel (Ngrok)

Mục tiêu: cho Client ở ngoài mạng trường kết nối tới Server TCP `8888` mà không đổi contract giao thức.

## 1. Chuẩn bị

1. Cài Ngrok và đăng nhập (`ngrok config add-authtoken <TOKEN>`).
2. Trên máy chạy Server: `run-server.bat` (mặc định `com.library.server.ServerMain` lắng nghe `8888`).
3. Mở terminal thứ hai:

```bash
ngrok tcp 8888
```

Ngrok in ra endpoint dạng `tcp://0.tcp.ap.ngrok.io:12345`. Giữ terminal này mở trong lúc demo.

## 2. Cấu hình Client

Trên máy Client, mở **Cài đặt kết nối** (`SettingsDialog`) và nhập:

- Host: phần hostname của endpoint, ví dụ `0.tcp.ap.ngrok.io`
- Port: phần port của endpoint, ví dụ `12345`

Hoặc sửa `config.properties` trong thư mục chạy Client:

```properties
server.ip=0.tcp.ap.ngrok.io
server.port=12345
```

Để trống ô Host/Port thì Client quay về `127.0.0.1:8888` (mặc định).

**Lưu ý:** UDP Discovery (`8889`) chỉ hoạt động trong LAN. Khi dùng tunnel, Client không bấm "Tự tìm Server" mà nhập host/port Ngrok thủ công. `PING` được phép gửi trước `LOGIN` để nút "Kiểm tra kết nối" hoạt động; các lệnh khác vẫn yêu cầu `LOGIN`.

## 3. Kiểm tra sau khi kết nối

1. Bấm **Kiểm tra kết nối**: phải nhận `OK` với dữ liệu là thời gian server (millis).
2. Đăng nhập `sv001 / 123`: phải thành công.
3. Mượn/trả sách, nhận realtime, phát thông báo multicast vẫn như trong LAN (multicast chỉ áp dụng trong cùng mạng; qua Internet không nhận được gói multicast).
4. Tải E-Book:
   - Từ `127.0.0.1` hoặc IP nội bộ (`192.168.x.x`, `10.x.x.x`, `172.16-31.x.x`): nhận file `<bookId>_full.pdf`.
   - Qua Ngrok: địa chỉ nguồn seen bởi Server là public, `InetAddress.isSiteLocalAddress()` trả `false` → Server gửi `<bookId>_preview.pdf`.
   - Trường hợp đặc biệt `127.0.0.1`: `isLoopbackAddress()` được xử lý như site-local để demo localhost vẫn tải full.

Server ghi log tương tự:

```text
[A2] TCP server listening on 8888 with fixed thread pool 50
[A3] discovery reply -> /192.168.1.12:54321
[A12] client connected: /<public-ip>:<source-port>
```

## 4. Trạng thái kiểm chứng

Các bước TCP/UDP/multicast/ebook đã được kiểm chứng bằng test JUnit trong repo. Việc chạy Ngrok thật với tài khoản/token bên ngoài chưa thực hiện trong môi trường này; cần test thủ công theo đúng 4 bước ở trên trước khi demo.
