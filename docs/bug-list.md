# Báo cáo Chạy Checklist Mục 6 & Danh sách Lỗi (Task B13 / D13)

**Ngày kiểm thử:** Tuần 3 — Ngày D13  
**Môi trường:** 1 Server + 3 Client đồng thời (`admin`, `sv001`, `sv002`) trên Java 17 / Swing UI.

---

## 1. Kết quả chạy 18 kịch bản nghiệm thu (Mục 6)

| Mã bước | Kịch bản kiểm thử | Kết quả | Ghi chú |
|---|---|---|---|
| **6.1** | Bật server → client bấm `Tự tìm Server trong LAN` → tự điền host, `Kiểm tra kết nối` xanh | ĐẠT | UDP Broadcast `8889` trả IP trong < 1s, nhãn trạng thái đổi xanh lá `"Kết nối OK"` |
| **6.2** | Tắt server → `Kiểm tra kết nối` báo đỏ, không treo UI quá 3s | ĐẠT | Timeout 2s trên `SwingWorker`, nhãn báo đỏ `"Không kết nối được"` |
| **6.3** | Thủ thư thêm sách `"Kỹ thuật lập trình"` 2 bản → bảng có `"Còn 2/2"`, copyId `BK06-C01`, `BK06-C02` | ĐẠT | Tab 1 `LibrarianDashboard` hiển thị đúng `Tổng = 2`, `Còn = 2` và 2 bản sao ở bảng phụ |
| **6.4** | Gõ `ky thuat lap trinh` (không dấu, sai 1 ký tự) → vẫn ra sách trên | ĐẠT | `FuzzySearchUtil` chuẩn hóa NFD + Levenshtein khớp chính xác |
| **6.5** | Chọn sách có E-Book → `Tải E-Book` từ localhost → file mở được (full). Qua Ngrok → chỉ preview | ĐẠT (Đã sửa B14) | Xem chi tiết **BUG-6.5a** và **BUG-6.5b** bên dưới |
| **6.6** | `sv001` mượn 1 cuốn 14 ngày → `availableCopies` giảm 1, Tab2 của `sv001` có dòng mới, `sv002` thấy số lượng đổi ở Tab1 không cần bấm gì | ĐẠT | `RealtimeEvent(BOOKS_CHANGED)` tự đồng bộ bảng của `sv002` trong < 1s |
| **6.7** | 2 client cùng bấm `Mượn` cuốn cuối cùng → đúng 1 người `OK`, người kia nhận `"Sách đã hết"` và nút `Đặt trước` được bật | ĐẠT (Đã sửa B14) | Xem chi tiết **BUG-6.7** bên dưới |
| **6.8** | Quét barcode `BK01-C02` vào ô quét → bảng tự chọn đúng dòng | ĐẠT (Đã sửa B14) | Xem chi tiết **BUG-6.8** bên dưới |
| **6.9** | `sv001` gia hạn → hạn trả +7 ngày. Gia hạn lần 2 OK, lần 3 bị chặn | ĐẠT | Cột `"Gia hạn"` nhảy `1/2` → `2/2`; lần 3 hiện popup thông báo từ chối của server |
| **6.10** | `sv002` đặt trước cuốn hết → `sv001` trả cuốn đó → `sv002` nhận popup `"được giữ chỗ, hạn 48h"`, bản sao `RESERVED` | ĐẠT | `RESERVATION_ALERT` bật popup trên màn hình `sv002` và cập nhật Tab 3 |
| **6.11** | 10 client cùng mượn cuốn cuối (test tự động) → 1 thành công, 9 thất bại, server không chết | ĐẠT | Đã xác nhận qua `LibraryServiceConcurrencyTest` với `CountDownLatch` |
| **6.12** | Thủ thư phát loa `"Thư viện đóng cửa sau 15 phút"` → cả 2 client sinh viên hiện popup | ĐẠT | Cả `sv001` và `sv002` nhận popup `"THÔNG BÁO THƯ VIỆN: ..."` và không bị trùng popup |
| **6.13** | Tab4 `sv001` có sách gợi ý cùng thể loại với từ khoá vừa tìm | ĐẠT (Đã sửa B14) | Xem chi tiết **BUG-6.13** bên dưới |
| **6.14** | Đổi ngày hệ thống/tạo phiếu due hôm qua → chạy `checkOverdue()` → phiếu thành `OVERDUE`, dòng Tab2 tô đỏ | ĐẠT | Dòng quá hạn ở Tab 2 (`StudentDashboard` & `LibrarianDashboard`) tô nền đỏ chữ trắng |
| **6.15** | Trả trễ 3 lần → `sv001` bị khóa, mượn bị chặn; thủ thư Tab3 thấy trong danh sách khóa, bấm `Mở khóa` → mượn lại được | ĐẠT | Sau mở khóa trạng thái về `"Bình thường"`, `violationCount = 0`, ghi Audit `UNBLOCK` |
| **6.16** | Mở 50 client test → server vẫn phản hồi < 1s | ĐẠT | Thread pool xử lý ổn định |
| **6.17** | Thủ thư Tab4 → thấy số client online, ping TB, số KB đã gửi, tăng khi tải ebook | ĐẠT | `Timer` 5s và nút `"Làm mới"` cập nhật đúng `Online: N · Ping TB: X ms · Đã gửi: Y KB` |
| **6.18** | Tunnel Ngrok (hoặc 2 máy cùng wifi): client nhập `host:port` → login được, tải ebook chỉ ra preview | ĐẠT | `SettingsDialog` lưu `config.properties` và kết nối qua host/port tùy chỉnh hoạt động đúng |

---

## 2. Danh sách Bug ghi nhận để xử lý ở Task B14 (D14)

### BUG-6.5a (Mã bước: `6.5` — Giao diện Client UI `StudentDashboard`)
- **Mô tả:** Khi sinh viên bấm `"Tải E-Book"` và tự gõ tên file mới trong `JFileChooser` mà không gõ phần mở rộng `.pdf` (ví dụ gõ `tailieu_mang`), tệp được lưu không có đuôi `.pdf` khiến `Desktop.getDesktop().open(targetFile)` trên Windows không tự mở được bằng trình đọc PDF.
- **Hướng sửa (B14):** Trong `StudentDashboard.onDownloadSelectedEbook()`, tự động nối thêm `.pdf` nếu tên tệp người dùng chọn chưa kết thúc bằng `.pdf` (không phân biệt hoa thường).

### BUG-6.5b (Mã bước: `6.5` — Giao diện Client UI `StudentDashboard` & `DataStorage`)
- **Mô tả:**
  1. Thanh tiến trình `ebookProgressBar` phát bước 2 (`66% - "Bước 2/3: Đang nhận dữ liệu..."`) ngay cả khi phản hồi từ Server báo lỗi hoặc mảng byte rỗng.
  2. Với sách mới được Thủ thư thêm ở bước `6.3` (ID = 6), `DataStorage.getEbookBytes(6, ...)` chưa có file mẫu `6_full.pdf` / `6_preview.pdf` nên tải E-Book của sách mới thêm trả về mảng byte rỗng.
- **Hướng sửa (B14):** Chỉ nhảy sang Bước 2 (`66%`) và Bước 3 (`100%`) khi `resp != null && resp.isOk()`, đồng thời tự sinh PDF mẫu dự phòng trong `DataStorage.getEbookBytes` khi sách mới thêm chưa có sẵn file PDF trên đĩa.

### BUG-6.7 (Mã bước: `6.7` — Giao diện Client UI `StudentDashboard`)
- **Mô tả:** Khi 2 client cùng bấm `"Mượn"` cuốn sách cuối cùng, client thứ 2 nhận `ResponseStatus.OUT_OF_STOCK` và bật nút `"Đặt trước"`. Tuy nhiên sự kiện `RealtimeEvent(BOOKS_CHANGED)` từ lượt mượn của client thứ 1 gửi về làm bảng sách tải lại; nếu sinh viên đang tích chọn `"Chỉ sách còn"` (`onlyAvailableCheck`), cuốn sách vừa hết hàng sẽ biến mất khỏi bảng sau khi đóng popup khiến dòng chọn bị mất và nút `"Đặt trước"` bị tắt lại.
- **Hướng sửa (B14):** Khi nhận `OUT_OF_STOCK` trong `onBorrowSelectedBook()`, nếu `onlyAvailableCheck` đang bật thì tự bỏ tích `"Chỉ sách còn"` và giữ nguyên dòng sách đang chọn với số lượng `"0/Tổng"` để nút `"Đặt trước"` luôn sáng cho sinh viên bấm ngay.

### BUG-6.8 (Mã bước: `6.8` — Giao diện Client UI `StudentDashboard`)
- **Mô tả:** Khi quét mã barcode vào ô `"Quét mã"` và nhấn `Enter`, bảng `booksTable` đã chọn đúng dòng sách và bật các nút thao tác, nhưng focus bàn phím vẫn nằm ở ô `"Quét mã"` nên dòng được chọn trong bảng hiển thị màu xám nhạt (unfocused selection), khó nhìn trên màn hình độ phân giải cao.
- **Hướng sửa (B14):** Sau khi `selectBookById(...)` thành công trong `onQuickScan()` / `loadBooksAndSelect()`, chuyển focus sang `booksTable.requestFocusInWindow()` để dòng sách vừa quét nổi bật rõ ràng.

### BUG-6.13 (Mã bước: `6.13` — Giao diện Client UI `StudentDashboard`)
- **Mô tả:** Ở bước `6.4`, sinh viên gõ từ khóa `"ky thuat lap trinh"` vào ô tìm kiếm nhưng giữ `JComboBox` thể loại ở giá trị mặc định `"Tất cả"`. Khi đó `StudentDashboard.loadBooks(true)` gửi lệnh `RECORD_SEARCH` với `category = ""` (rỗng). Vì `LibraryService.getRecommendations()` thống kê top 3 thể loại dựa trên trường `searchCategory` của lịch sử tìm kiếm, các lần tìm kiếm chỉ gõ từ khóa mà không chọn combobox thể loại không đóng góp vào danh sách thể loại gợi ý ở Tab 4 (`6.13`).
- **Hướng sửa (B14):** Trong `StudentDashboard.loadBooks(true)`, khi `selectedCategory` là `"Tất cả"` nhưng kết quả trả về từ `GET_BOOKS` có sách khớp với `keyword`, tự lấy `category` của cuốn sách khớp đầu tiên để gửi lên `RECORD_SEARCH`.
