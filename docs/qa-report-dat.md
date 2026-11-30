# Báo cáo kiểm thử QA – Remote School Library Management

- **Vai trò:** QA Engineer (kiểm thử độc lập, không sửa code nghiệp vụ/giao diện).
- **Ngày kiểm thử:** 2026-11-30.
- **Phạm vi:** `SPECIFICATION.md`, `README.md`, scripts `.bat`, toàn bộ `src/main/java` hiện có, `src/test/java`, dữ liệu khởi tạo trong `DataStorage`.
- **Ràng buộc đã tuân thủ:** không commit/push/merge; không sửa code nghiệp vụ/UI; không xóa/ghi đè dữ liệu dự án; các probe động chỉ chạy trên thư mục tạm trong `%TEMP%`.

## 1. Kết quả kiểm thử thực tế

### 1.1. Maven clean test

Lệnh đã chạy: `.\mvnw.cmd clean test` tại thư mục gốc dự án.

| Hạng mục | Kết quả thực tế |
|---|---|
| Exit code | `0` |
| Tổng số test | `64` |
| Failures / Errors / Skipped | `0 / 0 / 0` |
| Kết quả build | `BUILD SUCCESS` |
| Thời gian | `7.831 s` |
| Log | `%TEMP%\opencode\qa-mvn-clean-test.log` |

Phân bố test: `common` 11, `EndToEnd` 1, `server` 12, `service` 36, `storage` 4 (tổng 64). Thư mục `data/` của dự án **không tồn tại** trước và sau lệnh chạy test (test dùng thư mục tạm).

**Kết luận:** bộ test JUnit hiện tại xanh, nhưng độ phủ chủ yếu là service/server; không có test nào cho Client/Swing UI vì module client không tồn tại trong source tree.

### 1.2. Kiểm thử giao diện (GUI)

**Không tuyên bố đã kiểm thử giao diện.** Môi trường có phiên tương tác (`[Environment]::UserInteractive = True`, tiến trình `explorer` đang chạy), nhưng đã cố chạy `run-client.bat` và nhận kết quả:

```
Error: Could not find or load main class com.library.client.ClientMain
Caused by: java.lang.ClassNotFoundException: com.library.client.ClientMain
EXITCODE=1
```

Log: `%TEMP%\opencode\qa-run-client.log`. `target/classes/com/library/client/` cũng không tồn tại. Vì vậy **toàn bộ luồng Swing, trạng thái nút bấm, treo UI, popup multicast phía client và luồng reconnect đều KHÔNG thể kiểm thử được** trong trạng thái repo hiện tại.

### 1.3. Probe động bổ sung (chỉ đọc/ghi trong `%TEMP%`)

| Probe | Kết quả thực tế |
|---|---|
| Đăng nhập `sv001/123` rồi gửi `GET_ALL_BORROWS`, `GET_ALL_RESERVATIONS`, `GET_SERVER_STATS`, `QUICK_SCAN` | Cả 4 lệnh đều trả `OK` |
| Xóa `1_preview.pdf` trong data tạm, gọi `getEbookBytes(1, false)` | Trả về đúng nội dung file `1.pdf` (full) thay vì rỗng/lỗi |
| UDP discovery với server quảng cáo TCP port `7777` | Reply = `LIBRARY_SERVER:127.0.0.1` (không có port) |
| Mở 50 client giữ kết nối, client thứ 51 gửi `PING` | `SocketTimeoutException: Read timed out`, không có response |

---

## 2. Tóm tắt lỗi

| Mã | Mức độ | Chức năng | Trạng thái kiểm chứng |
|---|---|---|---|
| QA-001 | Blocker | Client/Swing, `run-client.bat` | Đã chạy thử, fail |
| QA-002 | Cao | Phân quyền đọc dữ liệu | Đã probe, fail |
| QA-003 | Cao | Đồng thời / thread pool | Đã probe, fail |
| QA-004 | Cao | E-Book theo vị trí mạng | Đã probe, fail |
| QA-005 | Cao | Lưu trữ `.dat` | Phân tích source |
| QA-006 | Trung bình | UDP auto-discovery | Đã probe, fail |
| QA-007 | Trung bình | Trả sách / đặt trước / realtime | Phân tích source |
| QA-008 | Trung bình | Mất kết nối / socket | Phân tích source |
| QA-009 | Trung bình | Overdue / 3-strike | Phân tích source |
| QA-010 | Trung bình | Cấu hình IP/Port, Ping UI | Phân tích source |
| QA-011 | Trung bình | Validate dữ liệu / ID | Phân tích source |
| QA-012 | Trung bình | Realtime targeted event / multi-login | Phân tích source |
| QA-013 | Trung bình | E-Book seed / PDF mẫu | Phân tích source |
| QA-014 | Thấp | Giám sát băng thông/độ trễ | Phân tích source |
| QA-015 | Thấp | Mật khẩu / audit actor | Phân tích source |
| QA-016 | Thấp | Script khởi động server | Phân tích source |
| QA-017 | Thấp | Cảnh báo hết hạn giữ chỗ | Phân tích source |

---

## 3. Chi tiết lỗi

### QA-001 — Không có Client/Swing nên không chạy được ứng dụng

- **Chức năng bị ảnh hưởng:** Toàn bộ giao diện LoginFrame, StudentDashboard, LibrarianDashboard, SettingsDialog, popup loa phát thanh, QR scanner UI, trạng thái nút bấm.
- **Bước tái hiện:** Chạy `.\run-client.bat` sau khi build.
- **Kết quả mong đợi:** Mở được cửa sổ đăng nhập Swing.
- **Kết quả thực tế:** `ClassNotFoundException: com.library.client.ClientMain`, exit code 1. `src/main/java` chỉ có `common`, `server`; không có package `com.library.client`; `target/classes` cũng không có lớp client.
- **Mức độ nghiêm trọng:** **Blocker** – sản phẩm chỉ chạy được server console.
- **File và dòng liên quan:** `run-client.bat:6`, `README.md:22-23`, `SPECIFICATION.md:175-188`, `src/main/java/com/library/server/net/ClientHandler.java` (lớp xử lý request phía server tồn tại, nhưng không có client tương ứng).
- **Đề xuất sửa:** Bổ sung/sao chép lại module client vào `src/main/java/com/library/client/` với đủ `ClientMain`, `LoginFrame`, `StudentDashboard`, `LibrarianDashboard`, `SettingsDialog`, network listener, UDP discovery client, multicast listener; sau đó chạy lại `build.bat` và `run-client.bat`. Nếu chưa kịp, phải ghi rõ trong báo cáo nộp đồ án là UI chưa hoàn thiện để không bị đánh giá nhầm là lỗi build.

### QA-002 — Sinh viên đọc được dữ liệu mượn và thống kê của toàn trường

- **Chức năng bị ảnh hưởng:** Phân quyền Librarian/Student, riêng tư dữ liệu mượn, giám sát mạng.
- **Bước tái hiện:** Mở 2 socket, đăng nhập `sv001/123`, gửi lần lượt `GET_ALL_BORROWS`, `GET_ALL_RESERVATIONS`, `GET_SERVER_STATS`, `QUICK_SCAN`.
- **Kết quả mong đợi:** 3 lệnh quản trị bị từ chối `UNAUTHORIZED`; chỉ thủ thư mới xem được.
- **Kết quả thực tế:** Cả 4 lệnh trả `OK` (probe thực tế). `requireLibrarian()` chỉ được gọi cho các lệnh audit/block/CRUD/announce/user.
- **Mức độ nghiêm trọng:** **Cao** – lộ toàn bộ phiếu mượn/đặt trước và địa chỉ IP client cho sinh viên thường.
- **File và dòng liên quan:** `src/main/java/com/library/server/net/ClientHandler.java:157-159` (chỉ kiểm tra đã login), `:190-191` (`GET_ALL_BORROWS`, `GET_ALL_RESERVATIONS`), `:247` (`GET_SERVER_STATS`), `:270-274` (`requireLibrarian`).
- **Đề xuất sửa:** Thêm `requireLibrarian()` vào nhánh `GET_ALL_BORROWS`, `GET_ALL_RESERVATIONS`, `GET_SERVER_STATS`. Giữ `QUICK_SCAN` cho sinh viên nhưng chỉ trả thông tin bản sao, không trả lịch sử mượn. Bổ sung test phân quyền âm (student gọi lệnh thủ thư phải trả `UNAUTHORIZED`).

### QA-003 — Thread pool cố định 50 gây treo client thứ 51

- **Chức năng bị ảnh hưởng:** Kết nối đồng thời, khả năng phục vụ "hàng trăm client", mất kết nối.
- **Bước tái hiện:** Giả sử server đã chạy. Mở 50 socket TCP, mỗi socket tạo `ObjectOutputStream` rồi giữ mở không gửi lệnh. Mở socket thứ 51, gửi `PING`.
- **Kết quả mong đợi:** Client thứ 51 vẫn nhận `PONG` trong thời gian ngắn.
- **Kết quả thực tế:** Client thứ 51 bị `SocketTimeoutException: Read timed out` (probe thực tế); server log "thread pool đầy" chỉ xảy ra khi `accept` bị reject, nhưng ở đây handler bị xếp hàng nên không bao giờ đọc stream.
- **Mức độ nghiêm trọng:** **Cao** – nghẽn kết nối khi số client vượt 50, sai yêu cầu "hàng trăm Client" tại `SPECIFICATION.md:59`.
- **File và dòng liên quan:** `src/main/java/com/library/server/net/LibraryServer.java:33` (`newFixedThreadPool(50)`), `:239-255` (accept loop), `src/main/java/com/library/server/net/ClientHandler.java:57-70` (vòng lặp `readObject` chiếm thread vĩnh viễn).
- **Đề xuất sửa:** Dùng `Executors.newCachedThreadPool()` hoặc virtual thread (`Executors.newVirtualThreadPerTaskExecutor()` trên Java 21) cho kết nối persistent; nếu giữ pool cố định thì phải tách reader thread khỏi worker pool hoặc giới hạn số connection kèm timeout và từ chối sớm có thông báo. Thêm test 51+ client.

### QA-004 — Client Internet có thể nhận file full khi thiếu file preview

- **Chức năng bị ảnh hưởng:** Phân quyền E-Book theo `isSiteLocalAddress()`, tải tài liệu nội bộ.
- **Bước tái hiện:** Tạo `DataStorage` tạm, xóa `data/ebooks/1_preview.pdf`, gọi `getEbookBytes(1, false)` (hoặc client tunnel gửi `DOWNLOAD_EBOOK` cho sách 1).
- **Kết quả mong đợi:** Không trả nội dung full; trả preview hoặc trả lỗi rõ ràng "không có bản xem trước".
- **Kết quả thực tế:** Probe trả về đúng nội dung `1.pdf` (`REMOTE_EQUALS_FALLBACK_FULL=true`), tức file dự phòng full; response vẫn là `OK`.
- **Mức độ nghiêm trọng:** **Cao** – bypass phân quyền nội bộ/ngoài trường trong điều kiện file preview bị thiếu.
- **File và dòng liên quan:** `src/main/java/com/library/server/storage/DataStorage.java:149-164` (fallback sang `bookId + ".pdf"` cho cả hai nhánh), `src/main/java/com/library/server/net/ClientHandler.java:192-196`, `src/main/java/com/library/server/service/LibraryService.java:606-609`.
- **Đề xuất sửa:** Tách rõ đường dẫn: `siteLocal ? full : preview`; nếu file preview không tồn tại thì trả `byte[0]` kèm status `ERROR`/message riêng, không fallback sang file full. Gắn `ebookFileName` theo từng book và validate tồn tại trước khi trả `OK`.

### QA-005 — File `.dat` hỏng bị đọc thành danh sách rỗng và ghi không nguyên tử

- **Chức năng bị ảnh hưởng:** Lưu trữ users/books/copies/borrows/reservations/audit/search_history.
- **Bước tái hiện (phân tích source):** Ghi bytes bất kỳ vào `users.dat` rồi khởi động server/đọc dữ liệu; hoặc mất điện trong lúc `save()` đang ghi.
- **Kết quả mong đợi:** Báo lỗi corrupt dữ liệu, giữ bản sao cũ, không âm thầm mất toàn bộ dữ liệu.
- **Kết quả thực tế:** `load()` bắt `IOException | ClassNotFoundException` rồi `return new ArrayList<>()` → đăng nhập/tra cứu thấy rỗng; `save()` mở `Files.newOutputStream` ghi đè trực tiếp nên file cũ có thể bị cắt hỏng giữa chừng.
- **Mức độ nghiêm trọng:** **Cao** – có thể mất sạch dữ liệu mà không có cảnh báo.
- **File và dòng liên quan:** `src/main/java/com/library/server/storage/DataStorage.java:166-181`, `:183-190`.
- **Đề xuất sửa:** Ghi file temp + `Files.move(..., ATOMIC_MOVE, REPLACE_EXISTING)`; với `load()` hỏng thì throw `IllegalStateException` kèm tên file và giữ backup `.bak`; không trả về list rỗng. Seed lại chỉ khi file thực sự chưa tồn tại (đã đúng ở `:52-56`).

### QA-006 — UDP discovery không trả port TCP thực tế

- **Chức năng bị ảnh hưởng:** "Tự tìm Server trong LAN", cấu hình động cổng TCP.
- **Bước tái hiện:** Khởi động server với advertised TCP port `7777`, gửi `DISCOVER_LIBRARY_SERVER` tới UDP discovery; đọc gói trả lời.
- **Kết quả mong đợi:** Gói trả lời chứa cả IP và port, ví dụ `LIBRARY_SERVER:127.0.0.1:7777`.
- **Kết quả thực tế:** Gói trả lời = `LIBRARY_SERVER:127.0.0.1` (probe thực tế); `advertisedTcpPort` được lưu nhưng không bao giờ đưa vào reply.
- **Mức độ nghiêm trọng:** **Trung bình** – auto-discovery chỉ đúng khi server chạy port mặc định 8888.
- **File và dòng liên quan:** `src/main/java/com/library/server/net/UdpDiscoveryServer.java:31-36`, `:83-86`; `src/main/java/com/library/server/net/LibraryServer.java:56-64`, `:73`; `SPECIFICATION.md:70-73`.
- **Đề xuất sửa:** Đổi reply thành `RESPONSE_PREFIX + address + ":" + port`; cập nhật client parse cả IP và port; thêm test với port tùy biến. Giữ tương thích ngược nếu client cũ chỉ đọc IP.

### QA-007 — `returnBook()` nhả lock trước khi phân phối lại bản sao

- **Chức năng bị ảnh hưởng:** Trả sách → đặt trước FIFO → realtime `BOOKS_CHANGED`, đồng bộ `availableCopies`.
- **Bước tái hiện (phân tích source):** Hai luồng cùng trả sách/chạy `expireReservations()`/đặt trước trong lúc `returnBook()` đã lưu phiếu trả nhưng chưa gọi `assignReservedCopy()`.
- **Kết quả mong đợi:** Trạng thái phiếu mượn, bản sao, `availableCopies` và reservation được cập nhật trong một giao dịch logic duy nhất.
- **Kết quả thực tế:** `globalLock` được nhả tại `:338`; `assignReservedCopy()` chạy ở `:345` và tự lấy lock lại. Trong khoảng đó `borrowBook()`/`reserveBook()` có thể đọc `books.dat` với `availableCopies` cũ hoặc reservation chưa được gán, dễ gây từ chối đặt trước sai ("Sách còn trong kho") hoặc sự kiện realtime lệch thứ tự.
- **Mức độ nghiêm trọng:** **Trung bình** – race window ngắn nhưng có thật dưới tải đồng thời.
- **File và dòng liên quan:** `src/main/java/com/library/server/service/LibraryService.java:305-338`, `:344-354`, `:496-554`.
- **Đề xuất sửa:** Gọi `assignReservedCopy()` bên trong cùng khối `synchronized (globalLock)` của `returnBook()` (tách thành private helper không tự khóa để tránh deadlock), và chỉ publish event sau khi mọi ghi dữ liệu hoàn tất.

### QA-008 — Không có read timeout/heartbeat cho kết nối persistent

- **Chức năng bị ảnh hưởng:** Mất kết nối, phát hiện client chết, giải phóng tài nguyên, realtime broadcast.
- **Bước tái hiện (phân tích source):** Client bị rút dây/mất WiFi mà không gửi FIN (half-open); handler vẫn nằm trong `readObject()`.
- **Kết quả mong đợi:** Server phát hiện sau một khoảng timeout, đóng socket, xóa session, giải phóng thread; client tự reconnect khi mạng lại.
- **Kết quả thực tế:** `socket.setTcpNoDelay(true)` là cấu hình duy nhất; không có `setSoTimeout`, không heartbeat/ping định kỳ phía server; `cleanup()` chỉ chạy khi `readObject()` ném lỗi hoặc `stop()` được gọi. Kết hợp QA-003, một client chết có thể chiếm thread vĩnh viễn.
- **Mức độ nghiêm trọng:** **Trung bình**.
- **File và dòng liên quan:** `src/main/java/com/library/server/net/ClientHandler.java:47-80`, `:347-356`; `src/main/java/com/library/server/net/LibraryServer.java:33`, `:163-169`.
- **Đề xuất sửa:** Đặt `socket.setSoTimeout(30_000)` và xử lý `SocketTimeoutException` bằng cách gửi `PING` kiểm tra rồi đóng nếu không có hoạt động; duy trì `lastSeen` trong `SessionRegistry`; phía client (khi có) implements reconnect/backoff.

### QA-009 — Quét quá hạn 00:00 chỉ đổi status, không ghi vi phạm

- **Chức năng bị ảnh hưởng:** Midnight scheduled overdue check, 3-strike rule, audit log.
- **Bước tái hiện (phân tích source):** Tạo phiếu mượn `dueDate` ở quá khứ, chạy `checkOverdue()` rồi kiểm tra `users.dat`/`audit.dat`.
- **Kết quả mong đợi:** Theo `SPECIFICATION.md:17,140,161`: quá hạn được đánh dấu, ghi audit, tăng `violationCount`; đạt 3 thì khóa tài khoản.
- **Kết quả thực tế:** `checkOverdue()` chỉ `setStatus(OVERDUE)`; strike chỉ tăng khi `returnBook()` phát hiện quá hạn (`:324-335`). Sinh viên không trả sách thì không bao giờ bị phạt tự động. Ngoài ra task chạy mỗi 1 phút (`:215-216`) nên "00:00" tại `:217` chỉ là lịch bổ sung, không đúng mô tả "tác vụ ngầm 00:00 hàng ngày".
- **Mức độ nghiêm trọng:** **Trung bình** – có thể tồn tại hai cái nhìn không nhất quán giữa bảng `OVERDUE` và hồ sơ vi phạm. Nếu sửa cần tránh tăng strike trùng lặp với `returnBook()`.
- **File và dòng liên quan:** `src/main/java/com/library/server/service/LibraryService.java:323-335`, `:635-650`; `src/main/java/com/library/server/net/LibraryServer.java:214-220`.
- **Đề xuất sửa:** Tách `applyOverdueStrike(record)` idempotent theo `borrowRecordId` (lưu flag/audit đã phạt); gọi từ cả `checkOverdue()` và `returnBook()` nhưng chỉ tăng một lần. Nếu giữ lịch 1 phút thì cập nhật lại tài liệu/spec hoặc bỏ schedule 00:00 trùng lặp.

### QA-010 — Thiếu `config.properties` và hộp thoại Cài đặt/Ping Test

- **Chức năng bị ảnh hưởng:** Cấu hình `server.ip`, `server.port`, placeholder `127.0.0.1:8888`, nút "Kiểm tra kết nối", Ngrok.
- **Bước tái hiện:** Tìm kiếm `config.properties`, `server.ip`, `server.port`, `SettingsDialog` trong toàn bộ source; quan sát script chạy.
- **Kết quả mong đợi:** Có file cấu hình mặc định và UI cho phép đổi host/port, để trống thì về mặc định, có nút ping.
- **Kết quả thực tế:** Không có file `config.properties`, không có code đọc/ghi cấu hình, không có `SettingsDialog`; `getServerStats()`/`PING` tồn tại ở server nhưng không có UI gọi. Client nói chung không tồn tại (QA-001).
- **Mức độ nghiêm trọng:** **Trung bình**.
- **File và dòng liên quan:** `SPECIFICATION.md:81-88`, `:176`, `README.md:51-63`; toàn bộ `src/main/java` (grep không có kết quả); `run-client.bat:6`.
- **Đề xuất sửa:** Implement `ConfigManager` đọc/ghi `config.properties` với fallback `127.0.0.1:8888`, dựng `SettingsDialog` trên LoginFrame và nút Ping gọi `CommandType.PING` bằng socket ngắn hạn trước khi login.

### QA-011 — Validate đầu vào yếu và tái sử dụng ID sau khi xóa sách

- **Chức năng bị ảnh hưởng:** Thêm sách, thêm bản sao, mượn với số ngày tùy chọn.
- **Bước tái hiện (phân tích source):** Gọi `addBook("", "", "", 0, -5)`; hoặc thêm sách (ID 6), xóa sách ID 6, thêm sách mới → ID lại là 6 và copyId `BK06-C01` trùng với bản sao cũ trong lịch sử.
- **Kết quả mong đợi:** Từ chối tiêu đề/tác giả/trống, năm và số bản sao không hợp lệ; ID mới không trùng ID đã dùng; ngày mượn ngoài 1..30 bị từ chối kèm thông báo.
- **Kết quả thực tế:** `Math.max(1, copies)` âm thầm thành 1; `nextId = max(current)+1` tái sử dụng ID đã xóa; `days <= 0 || days > 30` âm thầm thành 14; `reserveBook` chỉ dựa vào `availableCopies` có thể stale (xem QA-007).
- **Mức độ nghiêm trọng:** **Trung bình**.
- **File và dòng liên quan:** `src/main/java/com/library/server/service/LibraryService.java:270-271`, `:428-430`, `:652-687`, `:745-768`.
- **Đề xuất sửa:** Dùng bộ đếm ID bền vững (`next_book_id.dat` hoặc max(id từ mọi file lịch sử)); validate ở `ClientHandler.require*`/service với `LibraryException(ERROR, ...)`; trả lỗi thay vì clamp ngày; kiểm tra `copies` theo status thực tế của `BookCopy`.

### QA-012 — Đăng nhập trùng username làm mất session nhận sự kiện realtime

- **Chức năng bị ảnh hưởng:** Realtime event theo `targetUsername` (`RESERVATION_ALERT`, `HOLD_EXPIRING`, `VIOLATION_BLOCKED`), đa thiết bị.
- **Bước tái hiện (phân tích source):** Đăng nhập `sv001` trên hai client; client 2 login sau; server publish `RESERVATION_ALERT` tới `sv001`.
- **Kết quả mong đợi:** Mỗi session hợp lệ đều nhận thông báo, hoặc session cũ bị đ logout rõ ràng.
- **Kết quả thực tế:** `sessions.put(username, handler)` ghi đè session cũ; event chỉ tới handler cuối. Handler cũ vẫn giữ `username` nên vẫn thực hiện được lệnh mượn/trả.
- **Mức độ nghiêm trọng:** **Trung bình**.
- **File và dòng liên quan:** `src/main/java/com/library/server/net/SessionRegistry.java:29-35`, `:47-49`; `src/main/java/com/library/server/net/LibraryServer.java:182-191`; `src/main/java/com/library/server/net/ClientHandler.java:143-150`, `:161-165`.
- **Đề xuất sửa:** Map `username -> Set<ClientHandler>` và broadcast tới tất cả session, hoặc từ chối login thứ hai/đóng session cũ kèm event `FORCED_LOGOUT`. Thêm test hai session cùng user.

### QA-013 — E-Book mẫu là file PDF placeholder, sách mới không có file

- **Chức năng bị ảnh hưởng:** Seed data `data/ebooks`, nút tải E-Book cho sách thêm mới.
- **Bước tái hiện (phân tích source):** Khởi động server lần đầu; mở `1_full.pdf` bằng trình đọc PDF; thêm sách mới rồi gọi `DOWNLOAD_EBOOK` cho sách đó.
- **Kết quả mong đợi:** PDF mở được; sách có `hasEbook=true` thì tải được nội dung tương ứng.
- **Kết quả thực tế:** `createSamplePdf()` ghi chuỗi `%PDF-1.4` với `xref/startxref` cố định `178` (không tính offset thực tế) và không có nội dung trang thật, nên cần kiểm tra bằng trình đọc PDF trước khi demo; `addBook()` luôn gán `hasEbook=true` và `ebookFileName` nhưng **không tạo file PDF**, dẫn tới tải `byte[0]` với status `OK`.
- **Mức độ nghiêm trọng:** **Trung bình** (rủi ro demo tại đồ án).
- **File và dòng liên quan:** `src/main/java/com/library/server/storage/DataStorage.java:232-262`; `src/main/java/com/library/server/service/LibraryService.java:659-670`, `:606-609`.
- **Đề xuất sửa:** Dùng PDF mẫu thật (hoặc generate bằng thư viện PDF) và tính offset xref động; với `addBook`, tạo cặp file `_full/_preview` hoặc set `hasEbook=false` khi không có file; trả lỗi rõ ràng khi file rỗng.

### QA-014 — Giám sát mạng chỉ đếm byte gửi và đo thời gian xử lý server

- **Chức năng bị ảnh hưởng:** Socket Traffic & Latency Monitor (Bài 5).
- **Bước tái hiện (phân tích source):** Gọi `GET_SERVER_STATS()` rồi so sánh với định nghĩa "băng thông, độ trễ ping, trạng thái Socket" trong spec.
- **Kết quả mong đợi:** Có tốc độ truyền (MB/s), byte nhận + gửi, độ trễ đo theo round-trip thực tế, trạng thái từng socket.
- **Kết quả thực tế:** Chỉ có `totalBytesSent` cộng dồn tuyệt đối; không có byte nhận, không có cửa sổ thời gian để tính MB/s; `avgPingMs` là `System.nanoTime()` quanh `dispatch()` trên server, không phải RTT client↔server; chỉ liệt kê địa chỉ, không có trạng thái socket.
- **Mức độ nghiêm trọng:** **Thấp** (chức năng có nhưng sai ngữ nghĩa khi trình bày đồ án).
- **File và dòng liên quan:** `src/main/java/com/library/server/net/ServerStatsTracker.java:11-46`; `src/main/java/com/library/server/net/ClientHandler.java:115-128`, `:276-283`; `src/main/java/com/library/common/net/ServerStats.java:10-23`.
- **Đề xuất sửa:** Client gửi timestamp trong `Request`, server echo lại và client tính RTT;/server đếm cả byte nhận qua wrapper stream; giữ rolling window 60s để tính MB/s; thêm field trạng thái socket vào `ServerStats`.

### QA-015 — Mật khẩu lưu plaintext và audit ghi sai actor

- **Chức năng bị ảnh hưởng:** Bảo mật tài khoản, Audit Log E-Book.
- **Bước tái hiện (phân tích source):** Mở `users.dat` bằng ObjectInputStream; tải E-Book rồi xem `audit.dat`.
- **Kết quả mong đợi:** Mật khẩu được hash (PBKDF2/bcrypt), audit ghi đúng người thực hiện.
- **Kết quả thực tế:** `User.password` lưu chuỗi thường, so sánh trực tiếp tại `authenticate()`; `getEbook()` luôn ghi actor `"Hệ thống"` dù client đã đăng nhập.
- **Mức độ nghiêm trọng:** **Thấp** (đồ án học phần, nhưng dễ bị hỏi khi bảo vệ).
- **File và dòng liên quan:** `src/main/java/com/library/server/service/LibraryService.java:81-93`, `:606-609`; `src/main/java/com/library/server/storage/DataStorage.java:192-199`; `src/main/java/com/library/common/model/User.java:8-20`.
- **Đề xuất sửa:** Hash mật khẩu khi seed/đổi mật khẩu và dùng `PasswordMatcher`; truyền `username` từ `ClientHandler` vào `getEbook(bookId, siteLocal, username)` để audit đúng actor.

### QA-016 — `ServerMain` nuốt lỗi khởi động, script vẫn trả thành công

- **Chức năng bị ảnh hưởng:** `run-server.bat`, xử lý ngoại lệ khởi động.
- **Bước tái hiện:** Chiếm port 8888 bằng tiến trình khác rồi chạy `run-server.bat`.
- **Kết quả mong đợi:** Script báo lỗi và exit code khác 0 để CI/script phát hiện.
- **Kết quả thực tế:** `main()` catch `Exception`, in `[FATAL]` rồi kết thúc bình thường; `run-server.bat` không kiểm tra `errorlevel`, chỉ `pause`.
- **Mức độ nghiêm trọng:** **Thấp**.
- **File và dòng liên quan:** `src/main/java/com/library/server/ServerMain.java:9-18`, `run-server.bat:6`.
- **Đề xuất sửa:** `System.exit(1)` trong catch; trong bat thêm `if errorlevel 1 exit /b 1` trước `pause`.

### QA-017 — Cảnh báo "còn 6 tiếng" phát lại sau mỗi lần restart

- **Chức năng bị ảnh hưởng:** Hold Expiry Alert, tránh spam realtime.
- **Bước tái hiện (phân tích source):** Có reservation đang trong cửa sổ 6h, restart server, chờ tác vụ `expireReservations()` chạy.
- **Kết quả mong đợi:** Mỗi reservation chỉ nhận cảnh báo một lần trong suốt vòng đời.
- **Kết quả thực tế:** `expiringNotifiedIds` là `Set<Long>` trong bộ nhớ; khi restart set rỗng nên event `HOLD_EXPIRING` được gửi lại.
- **Mức độ nghiêm trọng:** **Thấp**.
- **File và dòng liên quan:** `src/main/java/com/library/server/service/LibraryService.java:31-32`, `:574-583`; `src/main/java/com/library/server/net/LibraryServer.java:215`.
- **Đề xuất sửa:** Lưu cờ `holdWarningSent` vào `ReservationRecord` (field mới, persistent) thay vì set in-memory; reset cờ khi gia hạn/gán lại bản sao.

---

## 4. Đối chiếu yêu cầu SPECIFICATION.md với code hiện tại

| # | Yêu cầu | Trạng thái trong repo | Ghi chú |
|---|---|---|---|
| 1 | Quản lý `BookCopy` theo bản sao | Đã triển khai server-side | `addCopy/removeCopy/getCopies/getCopyByBarcode` |
| 2 | Gia hạn +7 ngày, tối đa 2 | Đã triển khai | `renewBook()` kèm chặn reservation |
| 3 | Đặt trước FIFO | Đã triển khai server-side | `reserveBook/assignReservedCopy/expireReservations` |
| 4 | Lock hạt mịn theo bookId | Đã triển khai | QA-007 còn race nhỏ khi trả sách |
| 5 | Realtime broadcast | Nửa đúng | Server publish OK; không có client listener (QA-001, QA-012) |
| 6 | Quét 00:00 | Nửa đúng | Chạy mỗi phút + 00:00; chưa ghi strike (QA-009) |
| 7 | Audit log + 3-strike | Nửa đúng | Có log/strike khi trả; không có UI xem log (QA-001) |
| 8 | Fuzzy search | Đã triển khai | `FuzzySearchUtil`, 6 test xanh |
| 9 | Quét QR | Nửa đúng | Có `QUICK_SCAN` trả `BookCopy`; không có UI scanner/xuất ảnh QR |
| 10 | Gợi ý theo lịch sử | Đã triển khai server-side | `recordSearch/getRecommendations` |
| 11 | Hold 48h + cảnh báo 6h | Đã triển khai | QA-017 (restart phát lại) |
| 12 | Thread pool | Đã triển khai nhưng sai hiệu quả | QA-003 |
| 13 | E-Book qua socket + quyền vị trí | Đã triển khai nhưng lỗi fallback | QA-004, QA-013 |
| 14 | TCP tunnel (Ngrok) | Hướng dẫn có; code client dùng host/port tùy ý chưa có | QA-001, QA-010 |
| 15 | UDP Discovery | Đã triển khai nhưng thiếu port | QA-006 |
| 16 | Multicast loa phát thanh | Server gửi OK; client join group không có | QA-001; TTL=1 tại `MulticastAnnouncementService.java:31` chỉ đi trong subnet |
| 17 | Phân quyền `isSiteLocalAddress()` | Có, nhưng bypass | QA-004 |
| 18 | Traffic/latency monitor | Có dạng tối giản | QA-014 |
| – | `config.properties` + SettingsDialog + Ping Test | **Chưa có** | QA-010 |
| – | Login/Student/Librarian Swing UI | **Chưa có** | QA-001 |
| – | Email/Alert riêng cho sinh viên | **Chưa có** | Chỉ có `RealtimeEvent` nhắm username |
| – | Seed data 4 account/5 sách/15 bản/PDF | Có trong code | Chạy lần đầu tạo `data/`; PDF cần kiểm tra bằng trình đọc (QA-013) |

---

## 5. Checklist kiểm thử thủ công những chức năng chưa xác minh được

> Các mục này **chưa được kiểm thử**, vì không có client để thao tác. Cần chạy sau khi bổ sung module client.

### 5.1. Giao diện & trạng thái nút
- [ ] LoginFrame hiển thị đúng tiếng Việt UTF-8; placeholder host/port là `127.0.0.1` / `8888`.
- [ ] Để trống host hoặc port → tự fallback `127.0.0.1:8888`; nhập port sai kiểu → báo lỗi, không treo.
- [ ] Nút "Kiểm tra kết nối" trả PONG trong <2s, đổi màu/trạng thái nút đúng; server tắt → hiện lỗi, không freeze UI.
- [ ] Nút "Tự tìm Server trong LAN" điền IP và port (sau khi sửa QA-006) mà không cần gõ tay.
- [ ] Trong lúc gửi request mượn/trả/tải file, nút bị disable và có spinner; response về mới enable lại (kiểm tra double-click).
- [ ] Đổi tab nhanh trong lúc request đang chạy không gây `ConcurrentModificationException` trên JTable.
- [ ] Đóng cửa sổ trong lúc tải E-Book không để thread listener chạy tiếp (kiểm tra bằng log/tiến trình Java).
- [ ] Popup multicast hiện đúng nội dung thủ thư gửi, không chồng popup khi gửi liên tiếp 5 thông báo.
- [ ] Hiện thị cảnh báo đỏ cho sách quá hạn và badge "còn 6h" cho reservation đúng hạn.

### 5.2. Luồng nghiệp vụ end-to-end qua 2 client
- [ ] `sv001` mượn bản cuối cùng; `sv002` bấm Mượn cùng lúc → một người thành công, một người thấy gợi ý "Đặt trước".
- [ ] `sv002` đặt trước, `sv001` trả → bản sao chuyển `RESERVED`, `sv002` nhận realtime trong <2s.
- [ ] `sv002` không nhận trong 48h (có thể chỉnh đồng hồ máy test hoặc seed expiryDate) → phiếu `EXPIRED`, chuyển cho người kế tiếp FIFO.
- [ ] `sv002` bấm Hủy đặt trước khi đã có bản giữ chỗ → bản sao quay `AVAILABLE`, người kế tiếp nhậnassigned copy.
- [ ] Gia hạn bị từ chối khi có người đặt trước; gia hạn lần 3 bị chặn; sách quá hạn không gia hạn được.
- [ ] Quá hạn 3 lần → `isBlocked=true`, mượn/gia hạn bị chặn; thủ thư bấm "Mở khóa" → mượn lại bình thường.
- [ ] Quét QR/barcode bằng bàn phím máy quét USB (nhập nhanh có Enter) trả đúng `BookCopy`; quét mã không tồn tại báo lỗi.
- [ ] Tải E-Book từ localhost → file full; từ IP public/ngrok → preview; thực hiện sau khi sửa QA-004.

### 5.3. Mạng, mất kết nối, đồng thời
- [ ] Rút cable/WiFi client trong lúc đang mượn → server giải phóng session sau timeout (sau QA-008); client tự reconnect khi có mạng lại.
- [ ] Tắt server trong lúc 20 client đang mở → client hiện thông báo "mất kết nối", không exception dialog chồng chéo.
- [ ] 51 client đăng nhập đồng thời (sau QA-003) → tất cả đều dùng được.
- [ ] Chạy LAN 2 máy thật: UDP discovery tìm đúng IP **và port** sau QA-006.
- [ ] Chạy ngrok TCP: client nhập host/port tunnel đăng nhập được; E-Book chỉ nhận preview.
- [ ] Gửi 5 thông báo multicast liên tiếp; client join/leave group đúng (`224.0.0.100:9999`).

### 5.4. Dữ liệu & script
- [ ] Chạy `build.bat`, `run-server.bat`, `test.bat` trên máy sạch chỉ có JDK 17 (không cài Maven) để xác nhận wrapper tải dependency đúng.
- [ ] Xóa `data/` ở máy test (không phải máy đang có dữ liệu) → seed lại đúng 4 user, 5 sách, 15 bản, 3 file PDF/sách.
- [ ] Mở file PDF seed bằng Adobe/Edge → xác nhận có mở được hay không (QA-013).
- [ ] Corrupt `users.dat` trong máy test → server báo lỗi rõ ràng thay vì đăng nhập thất bại im lặng (sau QA-005).
- [ ] Thêm/xóa sách rồi thêm lại → kiểm tra ID/copyId không trùng lịch sử (QA-011).
- [ ] Kiểm tra log server không in mật khẩu hoặc nội dung nhạy cảm.

---

## 6. Khuyến nghị ưu tiên trước khi nộp đồ án

1. **QA-001:** có client chạy được thì mới demo được; đây là điểm chặn.
2. **QA-002, QA-003, QA-004:** lỗi phân quyền/nghẽn connection/bypass tài liệu – dễ bị hỏi khi bảo vệ.
3. **QA-005, QA-006:** mất dữ liệu và auto-discovery sai port.
4. **QA-009, QA-011, QA-012, QA-013:** chỉnh nghiệp vụ/validate để khớp spec.
5. Cập nhật lại `docs/bug-list.md` và `docs/kiem-thu-tong-hop.md` sau khi sửa để không còn khẳng định "0 lỗi tồn đọng" khi client chưa có.

---
*Không có file dữ liệu hoặc file source nghiệp vụ nào bị chỉnh sửa trong quá trình kiểm thử này.*

---

# PHẦN 2 — KIỂM THỬ NÂNG CAO BẰNG CODE (2026-11-30, phiên tiếp theo)

## 2.1. Phạm vi và cách chạy

- Giữ nguyên toàn bộ nội dung Phần 1. Phần 1 phản ánh trạng thái repo tại thời điểm đó (client chưa có trong source tree); hiện tại client đã tồn tại nên các kết luận QA-001/QA-010 đã cũ và được xác minh lại ở Phần 2.
- Đọc lại: `README.md`, `pom.xml`, `SPECIFICATION.md`, toàn bộ `src/main/java`, toàn bộ `src/test/java` và `docs/qa-report-dat.md`.
- Lệnh đã chạy:

| Lệnh | Mục đích | Kết quả |
|---|---|---|
| `.\mvnw.cmd test` (trước bổ sung) | Baseline | 78 test, 0 fail/error/skip, BUILD SUCCESS |
| `.\mvnw.cmd -Dtest=AdvancedQaVerificationTest test` | Chạy riêng test mới | 11 test, 0 fail/error/skip, BUILD SUCCESS |
| `.\mvnw.cmd test` (sau bổ sung) | Full regression | 89 test, 0 fail/error/skip, BUILD SUCCESS |

- Các probe một lần được biên dịch/chạy từ `%TEMP%\opencode` (`QaLiveProbe.java`, `QaUiProbe.java`, `QaThreadPoolProbe.java`), dùng `target/classes`, ghi dữ liệu vào thư mục tạm do `Files.createTempDirectory` tạo.
- Server demo đang chạy trên TCP `8888`/UDP `8889` (PID 17008) **không bị dừng, không bị ghi dữ liệu**; chỉ gửi `PING` từ probe cấu hình/UI. Mọi test JUnit dùng `@TempDir`; không test nào chạm `data/` của dự án. Không đổi ngày giờ hệ điều hành.

## 2.2. Rà soát test hiện có (78 test trước khi bổ sung)

| Nhóm | Số test | Chức năng đã được tự động hóa |
|---|---:|---|
| `common` | 11 | Serialization của Request/Response/model; Fuzzy Search 6 ca |
| `storage` | 4 | Seed 4 user/5 sách/15 bản/15 PDF, không re-seed, reset seed, full vs preview |
| `service` | 36 | Auth, search/gợi ý, borrow/return/quota/overdue/strike, renew/reserve/FIFO/expiry, clamp ngày, CRUD sách/copy/user, unblock, concurrency 10 luồng mượn bản cuối, lock theo bookId |
| `server` | 12 | Dispatch mọi CommandType, 10 client TCP tranh chấp bản cuối, ebook stream, multicast, realtime broadcast, scheduler, login/invalid payload, stats, UDP discovery |
| `client` | 14 | Config host/port, login, ping, listener realtime, UDP discovery client, luồng mượn/trả/gia hạn/đặt trước, QR PNG, 3-strike/unblock, announce, multicast, download PDF, validator UI (headless thì skip) |
| `EndToEnd` | 1 | Vòng đời đầy đủ login → tìm → mượn → gia hạn → tải ebook → trả → đặt trước FIFO |

**Kết luận:** Không viết lại các test sau vì đã có và đủ bao phủ: mượn bản cuối cùng (cả service lẫn TCP), overdue strike khi trả, 3-strike/unblock cờ, FIFO, hết hạn giữ chỗ có seed `expiryDate`, chuyển cho người kế tiếp, request sai/thiếu tham số, ping OK/KO, full vs preview ebook.

## 2.3. Kết quả kiểm thử nâng cao

| Nhóm | Test case | Kỳ vọng | Thực tế | Kết quả | File/dòng liên quan | Nguyên nhân / đề xuất |
|---|---|---|---|---|---|---|
| Đồng thời tranh chấp bản cuối | `LibraryServiceConcurrencyTest.testTenThreadsBorrowLastCopy:33`; `ConcurrentBorrowNetworkTest.tenRealTcpClientsRaceForLastCopyThreeTimes:28` | 1 thành công, 9 `OUT_OF_STOCK` | Đúng trong 3 vòng TCP, 10 luồng service | **PASS** (test cũ) | `LibraryService.java:193-268` | Không sửa. |
| Nhất quán số bản khi mượn/trả đồng thời | `AdvancedQaVerificationTest.concurrentBorrowReturnKeepsCopyAndBookCountsConsistent:93`: 3 trả + 3 mượn cùng lúc | `availableCopies` = số `AVAILABLE`; không trùng `copyId` đang mượn; tổng bản = 3 | Tất cả invariant đúng sau khi 6 luồng kết thúc | **PASS** (test mới) | `LibraryService.java:305-356`, `:498-556` | Chưa tái hiện được race của QA-007. Giữ cảnh báo source-level: `returnBook` nhả `globalLock` trước `assignReservedCopy`. Đề xuất gom vào cùng transaction logic nếu siết hơn. |
| Giới hạn 3 cuốn khi gửi nhiều request đồng thời | `AdvancedQaVerificationTest.concurrentQuotaRequestsNeverExceedThree:50`: 8 request cùng lúc trên 5 đầu sách | 3 OK, 5 `QUOTA_EXCEEDED` | Đúng 3/5, không có lỗi khác | **PASS** (test mới) | `LibraryService.java:218-222` | Không sửa. |
| Phiếu quá hạn | `AdvancedQaVerificationTest.overdueScanMarksStatusOnlyWithoutAddingStrike:162`: seed `dueDate` quá khứ rồi `checkOverdue()` | Chuyển `OVERDUE`; **không** tăng strike; strike chỉ xảy ra khi trả trễ | Đúng: status `OVERDUE`, violationCount 0, không có audit `OVERDUE_STRIKE` | **PASS** (test mới) | `LibraryService.java:643-661`, `:324-342`; `SPECIFICATION.md:140,161` | Đây là hành vi theo đặc tả: §4.8 chỉ đổi status, §4.4 mới cộng strike lúc trả. QA-009 trong Phần 1 được **điều chỉnh**: không phải lỗi nghiệp vụ; chỉ là lịch chạy "mỗi phút + 00:00" rộng hơn câu chữ "00:00 hàng ngày". |
| 3-Strike khóa tài khoản | `BorrowReturnTest.testReturnThreeStrikesBlocked:115`; `BusinessBoundaryTest.testBoundaryThreeStrikesAndUnblock:152` | 3 lần trả trễ → `blocked=true`, violationCount=3 | Đúng | **PASS** (test cũ) | `LibraryService.java:324-342` | Không sửa. |
| Mở khóa rồi mượn lại | `AdvancedQaVerificationTest.threeStrikesUnblockThenBorrowSucceeds:186` | Sau 3 strike: mượn bị `BLOCKED`; sau `unblockUser`: mượn thành công | Đúng; violationCount reset 0, blocked=false | **PASS** (test mới) | `LibraryService.java:626-641`, `:201-207` | Không sửa. |
| Hàng đợi FIFO | `RenewReserveTest.testReturnAutoAllocationFIFO:76`; `EndToEndFullSystemTest.testFullWorkflowLifecycle:42` | Người đặt cũ nhất nhận bản trả, có `expiryDate`, có thể mượn | Đúng | **PASS** (test cũ) | `LibraryService.java:498-556` | Không sửa. |
| Hết hạn giữ chỗ 48h | `RenewReserveTest.testExpireReservation:102` (ghi `expiryDate = now-1h` vào `.dat` tạm) | `EXPIRED`, nhả bản cho người kế tiếp | Đúng | **PASS logic có seed** (test cũ) | `LibraryService.java:518`, `:565-592` | Không đổi đồng hồ hệ điều hành; **SKIP** kiểm chờ 48h thực. Đề xuất thêm `Clock` injectable nếu cần test thời gian thật. |
| Chuyển quyền giữ chỗ | Cùng `testExpireReservation:102` | `sv005` nhận `assignedCopyId` của `sv001` sau khi `sv004` hết hạn | Đúng | **PASS** (test cũ) | `LibraryService.java:565-604` | Không sửa. |
| Cảnh báo trước 6h | `BusinessBoundaryTest.testHoldExpiringNotificationSentOnlyOnce:122` | Chỉ phát 1 event dù chạy 3 lần | Đúng | **PASS** (test cũ) | `LibraryService.java:576-586` | Cảnh báo phát lại sau restart (QA-017) vẫn là rủi ro source-level, không tái hiện trong phiên này. |
| Khởi động lại Server | `AdvancedQaVerificationTest.restartWithSameStoragePreservesBorrowsAndReturnWorks:215`: tạo service 2 trên cùng `@TempDir` | Phiếu mượn, trạng thái copy, `availableCopies=2` được giữ; trả lại được | Đúng; sau trả `availableCopies=3` | **PASS** (test mới) | `DataStorage.java:96-150`, `:188-212` | Không sửa. Ghi chú QA-005 (ghi `.dat` không nguyên tử) vẫn là rủi ro khi mất điện, không mô phỏng được bằng test đơn thường. |
| Ngắt kết nối bất thường | `AdvancedQaVerificationTest.abruptDisconnectRemovesRegisteredSession:239`: login xong `close()` với `SO_LINGER(0)` gây RST | Server nhận `Connection reset`, xóa handler + session trong registry | Đúng trong <3s; `registry.size()=0`, `sessions.isEmpty()` | **PASS** (test mới) | `ClientHandler.java:57-79`, `:359-368`; `SessionRegistry.java:18-26` | Không sửa cho trường hợp có FIN/RST. **SKIP** half-open (rút dây không gửi FIN/RST): code không có `setSoTimeout`/heartbeat (`ClientHandler.java:50`). |
| 51 client đồng thời | Probe `QaThreadPoolProbe.java` (server tạm, 50 socket idle + client 51 gửi PING) | Client 51 nhận `PONG` trong 2s theo `SPECIFICATION.md:59` | `CLIENT_51_RESPONSE=TIMEOUT` | **FAIL** (probe thực tế) | `LibraryServer.java:33` (`newFixedThreadPool(50)`); `ClientHandler.java:57-70` (vòng `readObject()` chiếm thread); log `[A2] TCP server listening ... fixed thread pool 50` | **Lỗi thật, QA-003 được xác nhận lại.** Nguyên nhân: worker bị chiếm bởi connection persistent nên request xếp hàng. Đề xuất `newCachedThreadPool()`/virtual thread hoặc tách reader khỏi worker pool + idle timeout. |
| Phân quyền STUDENT/ADMIN | `AdvancedQaVerificationTest.studentCannotUseExplicitLibrarianCommands:262` | Student bị `UNAUTHORIZED` cho audit, users, unblock, add book, announce | Đúng cả 5 lệnh | **PASS** (test mới) | `ClientHandler.java:282-285` | Không sửa cho các lệnh thủ thư rõ ràng. |
| Phân quyền dữ liệu liên sinh viên | Probe `QaLiveProbe.java`: student `sv001` gọi `GET_ALL_BORROWS`, `GET_ALL_RESERVATIONS`, `GET_SERVER_STATS`, `QUICK_SCAN`, `GET_MY_BORROWS` | spec không cấm rõ 3 lệnh đọc toàn trường; UI Lib tabs 2/4 gợi ý đây là dữ liệu thủ thư | Tất cả trả `OK` | **SKIP / observation** | `ClientHandler.java:190-191`, `:251` (không gọi `requireLibrarian`); so sánh `:202-212`, `:260-276` | Chưa kết luận là lỗi vì `SPECIFICATION.md` không đặt tên 3 lệnh này. Nếu muốn tách quyền theo UI, bổ sung rõ vào spec rồi thêm test âm; không tự đổi nghiệp vụ trong phiên QA này. |
| Request sai/thiếu tham số | `ServerLoginTest.garbageObjectAndInvalidPayloadDoNotKillServer:61` | Gói rác, thiếu key, sai kiểu → `ERROR`, server sống | Đúng | **PASS** (test cũ) | `ClientHandler.java:120-135`, `:309-357` | Không sửa. |

## 2.4. Xác minh 6 vấn đề ghi nhận thủ công

| Vấn đề thủ công | Cách kiểm chứng thực tế | Kỳ vọng theo `SPECIFICATION.md` | Thực tế | Kết quả | File/dòng | Phân loại & đề xuất |
|---|---|---|---|---|---|---|
| Host trống vẫn hiện "Kết nối OK" | `QaUiProbe.java` reflect `LoginFrame.onPingTest`, set host `"   "`, đọc `statusLabel`; `QaLiveProbe.java` gọi `LibraryClient.testConnection` | §2.4: để trống → `127.0.0.1:8888` | `RESOLVE_HOST_BLANK=127.0.0.1`; `UI_HOST_BLANK=Kết nối OK`; `PING_BLANK_HOST=true` | **PASS** | `ClientConfig.java:34-39`; `LoginFrame.java:187-193,212-245`; `LibraryClient.java:216-239` | **Hành vi thiết kế, không phải lỗi.** Server demo đang chạy ở 8888 nên OK là đúng. |
| Port `abc` / `99999` vẫn OK | Cùng 2 probe, set portField = `abc` rồi `99999` | §2.4: giá trị không hợp lệ → fallback 8888 | `RESOLVE_PORT_ABC=8888`, `RESOLVE_PORT_99999=8888`; `UI_PORT_ABC=Kết nối OK`, `UI_PORT_99999=Kết nối OK`; ping cả hai true | **PASS** | `ClientConfig.java:41-53`; test cũ `ClientConnectTest.testClientConfigDefaultsAndSaveLoad:79` | **Thiết kế, không phải lỗi.** Nếu muốn báo lỗi nhập sai thay vì fallback, phải đổi spec/UX; hiện đúng spec. |
| Thiếu validation email khi thêm SV | `AdvancedQaVerificationTest.malformedEmailIsStoredAsIs:284` gọi `addUser` với `"not-an-email"` | §3 chỉ liệt kê field `email`; không có rule định dạng/duplicate | User được tạo, email lưu nguyên vẹn | **PASS theo spec / SKIP như lỗi** | `LibraryService.java:891-912`; `LibrarianDashboard.java:1706-1715` | **Không vi phạm đặc tả**, nhưng là enhancement hợp lý: validate regex + uniqueness ở service và báo ngay trên dialog. Không sửa trong QA này. |
| Mượn nhiều bản cùng đầu sách | `AdvancedQaVerificationTest.sameTitleCannotBeBorrowedTwiceAndThreeDifferentTitlesAreAllowed:292` (test đã cập nhật theo nghiệp vụ mới, xem Phần 3) | Mỗi SV chỉ được mượn 1 bản/đầu sách: request trùng trả `ERROR` và không làm đổi số bản; vẫn mượn tối đa 3 đầu sách khác nhau | Mượn lại sách 1 bị `ERROR`, danh sách `copyId`, số bản `AVAILABLE` và `availableCopies` giữ nguyên; mượn sách 2, 3 thành công; sách 4 `QUOTA_EXCEEDED` | **PASS** (test cập nhật) | `LibraryService.java:264-272`; test cập nhật tại dòng 292 | Kết luận "hành vi thiết kế" ở Phần 2 đã bị thay thế bởi nghiệp vụ mới sau merge `origin/main`; không sửa production code. |
| Gợi ý sách không đổi rõ ràng | `AdvancedQaVerificationTest.recommendationsChangeAfterSearchHistory:306`: before/after 3 lần search thể loại "Cấu trúc dữ liệu" | §4.2: gợi ý theo lịch sử tìm kiếm gần đây | Item đầu thay từ `id=1` sang `id=2` sau khi search | **PASS** | `LibraryService.java:135-187`; `StudentDashboard.java:611`, `:1088-1124` | **Không phải lỗi thuật toán.** Dữ liệu seed 5 sách/5 thể loại nên phần filler dễ gây cảm giác "không đổi". Đề xuất UX: thêm nhãn "vì bạn tìm ...". |
| Audit E-Book ghi "Hệ thống" | `AdvancedQaVerificationTest.ebookDownloadAuditActorIsSystem:318` đọc `AuditLog` sau `getEbook(1,true)` | §3 đặt tên field `actorUsername`; §4.7 chỉ nói "ghi nhận hành động" | actor = `"Hệ thống"` | **FAIL (ngữ nghĩa, mức thấp)** | `LibraryService.java:611-616` (hard-coded `"Hệ thống"`); `AuditLog.java:12`; `ClientHandler.java:192-200` có `username` nhưng không truyền xuống | Lỗi thực theo ngữ nghĩa `actorUsername`, dù chưa vi phạm câu chữ spec. Xác nhận lại QA-015. Đề xuất đổi chữ ký `getEbook(bookId, siteLocal, username)` và truyền `username` từ `ClientHandler`, đồng bộ test cũ. |

## 2.5. Tổng hợp

- **Số lượng test JUnit:** baseline 78 → bổ sung 11 → cuối cùng **89 test / 0 failure / 0 error / 0 skip**.
- **Test mới bổ sung:** 11, đều nằm trong `src/test/java/com/library/server/AdvancedQaVerificationTest.java` (dòng 50, 93, 162, 186, 215, 239, 262, 284, 292, 306, 318). Không test nào trùng với test cũ được liệt kê ở §2.2.
- **Probe một lần:** 4 (`QaLiveProbe`, `QaUiProbe`, `QaThreadPoolProbe`, cộng lần chạy xác nhận full suite), không lưu trong repo.
- **Lỗi/điểm cần xử lý xác nhận trong phiên này:**
  1. `QA-003` — client thứ 51 bị timeout do pool cố định 50 (**FAIL, cao**).
  2. `QA-015` — actor audit E-Book luôn là `"Hệ thống"` (**FAIL, thấp/ngữ nghĩa**).
  3. Quyền đọc `GET_ALL_BORROWS`/`GET_ALL_RESERVATIONS`/`GET_SERVER_STATS` cho student (**observation, cần quyết định đặc tả**).
- **Không phải lỗi (đã phân loại rõ):** host trống, port `abc`/`99999`, gợi ý "không đổi", email chưa validate (enhancement), overdue scan không cộng strike (đúng §4.8). Riêng "multi-copy cùng đầu sách" không còn được chấp nhận: nghiệp vụ mới chặn trùng đầu sách (xem Phần 3).
- **Rủi ro source-level còn giữ từ Phần 1, không tái hiện được bằng test an toàn:** QA-004/QA-005/QA-006/QA-007/QA-008/QA-013/QA-014/QA-016/QA-017. Riêng QA-001/QA-010 đã cũ vì module client hiện đã tồn tại và UI probe chạy được (`HEADLESS=false`).
- **Chưa thể xác minh:** chờ 48h/6h theo đồng hồ thật (chỉ seed `expiryDate`); half-open TCP không FIN/RST; LAN 2 máy thật, ngrok/public IP (nhánh `siteLocal=false`), multicast khác subnet; mở PDF bằng trình đọc ngoài; dialog modal "Thêm sinh viên" trên UI (mới kiểm chứng service); crash giữa các lần `save()` `.dat`.
- **File thay đổi trong phiên này:** `src/test/java/com/library/server/AdvancedQaVerificationTest.java` (mới), `docs/qa-report-dat.md` (phần bổ sung này). Không sửa `src/main/java`, không sửa UI, không sửa `SPECIFICATION.md`, không commit/push/PR.
- **Local changes có sẵn được giữ nguyên:** `src/main/java/com/library/client/ui/StudentDashboard.java` (modified), `config.properties`, `qr/` (untracked). Probe chỉ ghi trong `%TEMP%\opencode`.

*Phần 2 kết thúc. Mọi kết quả PASS ở trên đều đến từ lệnh chạy thực tế/probe thực tế, không phải suy luận từ source.*

---

# PHẦN 3 — CẬP NHẬT THEO NGHIỆP VỤ "KHÔNG MƯỢN TRÙNG ĐẦU SÁCH" (2026-11-30)

- **Bối cảnh:** `feat/dat-qa` đã merge `origin/main`; `LibraryService.borrowBook()` (`src/main/java/com/library/server/service/LibraryService.java:264-272`) hiện từ chối sinh viên đang mượn bản sao khác của cùng `bookId` bằng `LibraryException(ResponseStatus.ERROR, ...)`. Test cũ `sameTitleCanBeBorrowedUpToQuota` kỳ vọng mượn được 3 bản cùng đầu sách nên bị error.
- **Kết luận được cập nhật:** kết luận của Phần 2 ("mượn nhiều bản cùng đầu sách là hành vi thiết kế") **không còn đúng**. Hành vi đúng: mỗi sinh viên chỉ có 1 phiếu mượn đang hoạt động cho mỗi đầu sách; request trùng bị từ chối với mã `ERROR`, không ghi phiếu mới và không làm đổi trạng thái/số lượng bản sao; sinh viên vẫn mượn tối đa 3 đầu sách **khác nhau**, đầu sách thứ 4 bị `QUOTA_EXCEEDED`.

| Hạng mục | Kết quả thực tế |
|---|---|
| Lệnh chạy | `.\mvnw.cmd clean test` tại thư mục gốc |
| Exit code | `0`, `BUILD SUCCESS` |
| Tổng test | 89 |
| Failures / Errors / Skipped | `0 / 0 / 0` (trước cập nhật: 1 error tại test cũ) |
| Thời gian | 11.802 s |
| Log | `%TEMP%\opencode\qa-mvn-clean-test-merge.log` |

**Kiểm chứng trong test đã cập nhật** (`src/test/java/com/library/server/AdvancedQaVerificationTest.java:292`, đổi tên thành `sameTitleCannotBeBorrowedTwiceAndThreeDifferentTitlesAreAllowed`):

- Lần 2 mượn `bookId=1`: `ResponseStatus.ERROR`, thông báo chứa "không thể mượn trùng đầu sách"; số phiếu mượn của `sv001` vẫn là 1.
- Sau request bị từ chối: danh sách `copyId` của sách 1, tổng số bản (3), số bản `AVAILABLE` (2) và `Book.availableCopies` (2) đều giữ nguyên; sách 4 (bị từ chối do quota) cũng giữ nguyên 3 bản `AVAILABLE`.
- `sv001` mượn thành công các `bookId` 1, 2, 3 (3 đầu sách khác nhau); request sách 4 trả `QUOTA_EXCEEDED`.

**Phạm vi thay đổi:** chỉ `src/test/java/com/library/server/AdvancedQaVerificationTest.java` và `docs/qa-report-dat.md`. Không sửa `src/main/java`, không đổi dữ liệu demo, không commit/push.
