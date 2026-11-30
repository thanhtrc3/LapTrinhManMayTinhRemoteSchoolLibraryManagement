package com.library.server.storage;
import com.library.common.model.*;
import java.nio.file.*;
import java.time.*;
import java.util.*;

/** Creates an isolated demo snapshot; never overwrites an existing directory. */
public class DemoDataSeeder {
  static final String[] DEMO_AUTHORS = {
    "Nguyễn Văn Hùng", "Trần Thị Thùy", "Lê Đức Mạnh", "Phạm Hải Long", "Nguyễn Văn Hùng",
    "Võ Thanh Tùng", "Đặng Minh Triết", "Trần Thị Thùy", "Lê Đức Mạnh", "Bùi Quang Nhật",
    "Hoàng Văn Nam", "Đỗ Thị Lan Anh", "Nguyễn Hữu Khoa", "Hoàng Văn Nam", "Vũ Đình Hiếu",
    "Đỗ Thị Lan Anh", "Trịnh Văn Đức", "Nguyễn Hữu Khoa", "Phan Văn Tài", "Lê Thị Kim Oanh",
    "Trần Minh Đức", "Phan Văn Tài", "Nguyễn Đăng Khoa", "Lê Thị Kim Oanh", "Trần Minh Đức",
    "Nguyễn Bá Hải", "Cao Thị Mỹ Linh", "Đặng Văn Phúc", "Nguyễn Bá Hải", "Hồ Minh Tân",
    "Cao Thị Mỹ Linh", "Đặng Văn Phúc", "Bùi Văn Khôi", "Trần Ngọc Hà", "Lại Văn Sơn",
    "Bùi Văn Khôi", "Trần Ngọc Hà", "Nguyễn Công Minh", "Đinh Văn Phong", "Nguyễn Thị Bảo Châu",
    "Đinh Văn Phong", "Lê Văn Thắng", "Nguyễn Thị Bảo Châu", "Nguyễn Văn Dũng", "Trần Thị Hồng Nhung",
    "Nguyễn Văn Dũng", "Phạm Văn Cường", "Trần Thị Hồng Nhung", "Vũ Thị Thanh Thảo", "Nguyễn Văn Lộc",
    "Vũ Thị Thanh Thảo", "Đặng Thị Thu Hương", "Trần Thị Mai Anh", "Lê Hoàng Yến", "Đỗ Minh Ngọc",
    "Lê Hoàng Yến", "Nguyễn Thị Mỹ Duyên", "Phạm Văn Hưng", "Nguyễn Thị Mỹ Duyên", "Vũ Thị Ánh Tuyết"
  };
 public static void main(String[] args) throws Exception {
  Path dir=Path.of(args.length==0?"data-demo":args[0]);
  if(Files.exists(dir)) throw new IllegalStateException("Destination already exists: "+dir);
  DataStorage s=new DataStorage(dir);
  var books=new ArrayList<Book>(); var copies=new ArrayList<BookCopy>(); var users=new ArrayList<User>();
  var borrows=new ArrayList<BorrowRecord>(); var reservations=new ArrayList<ReservationRecord>(); var audit=new ArrayList<AuditLog>(); var history=new ArrayList<SearchHistoryItem>();
  String[] categories={"Lập trình","Mạng máy tính","Cơ sở dữ liệu","Trí tuệ nhân tạo","Công nghệ phần mềm","An toàn thông tin","Toán học","Kinh tế","Ngoại ngữ","Kỹ năng mềm"};
  String[][] titles={{"Java căn bản","Python thực hành","C# và .NET","Lập trình C++","JavaScript hiện đại","Flutter nhập môn","Lập trình hướng đối tượng","Cấu trúc dữ liệu","Giải thuật thực hành","Phát triển Web"},{"TCP/IP căn bản","Lập trình Socket","Mạng LAN","Định tuyến mạng","Giao thức HTTP","Quản trị mạng","Mạng không dây","Điện toán đám mây"},{"SQL căn bản","Thiết kế cơ sở dữ liệu","Chuẩn hóa dữ liệu","SQL Server thực hành","Giao dịch cơ sở dữ liệu","NoSQL nhập môn","Tối ưu truy vấn"},{"Machine Learning","Deep Learning","Xử lý ngôn ngữ tự nhiên","Thị giác máy tính","Khai phá dữ liệu","AI có trách nhiệm","Thống kê cho AI"},{"Kiến trúc phần mềm","Kiểm thử phần mềm","Quản lý dự án Agile","Thiết kế API","Git thực hành","Phân tích yêu cầu"},{"An toàn mạng","Mật mã học","Bảo mật Web","Quản lý rủi ro","An toàn dữ liệu"},{"Toán rời rạc","Đại số tuyến tính","Xác suất thống kê","Giải tích","Logic toán"},{"Kinh tế vi mô","Kinh tế vĩ mô","Quản trị học","Tài chính căn bản"},{"Tiếng Anh công nghệ","Tiếng Anh giao tiếp","Tiếng Nhật nhập môn","Tiếng Anh học thuật"},{"Kỹ năng thuyết trình","Quản lý thời gian","Làm việc nhóm","Tư duy phản biện"}};
  int id=0; for(int g=0;g<titles.length;g++) for(String title:titles[g]) {id++; int n=id<=8?1:3+(id%3); boolean ebook=id<=20; books.add(new Book(id,"DEMO-"+String.format("%04d",id),title,authorFor(id),categories[g],2020+id%6,n,n,ebook,ebook?id+"_full.pdf":null)); for(int c=1;c<=n;c++){String k=String.format("BK%02d-C%02d",id,c); copies.add(new BookCopy(k,id,"BC-"+k,"LIB|"+k+"|BC-"+k,CopyStatus.AVAILABLE));}}
  users.addAll(s.loadUsers()); String[] surnames={"Nguyễn","Trần","Lê","Phạm","Võ","Hoàng"}; String[] names={"Minh Anh","Thanh Bình","Gia Huy","Ngọc Linh","Quang Minh","Thu Hà","Đức Anh","Bảo Ngọc","Hải Nam"};
  for(int i=4;i<=30;i++){String u=sv(i); users.add(new User(u,"123",surnames[i%6]+" "+names[i%9],Role.STUDENT,u+"@student.edu.vn",3,i>=29?3:0,i>=29));}
  LocalDate today=LocalDate.now(); LocalDateTime now=LocalDateTime.now(); long aid=0;
  for(int i=0;i<30;i++){int b=21+i; int student=i<6?29+i/3:4+i%25; Book book=books.get(b-1); String k=String.format("BK%02d-C01",b); LocalDate start=today.minusDays(90-i); LocalDate due=start.plusDays(14); LocalDate returned=due.plusDays(i<6?2:-2); borrows.add(new BorrowRecord(i+1,k,b,book.getTitle(),sv(student),start,due,returned,BorrowStatus.RETURNED,0)); audit.add(new AuditLog(++aid,start.atTime(9,0),AuditAction.BORROW,sv(student),"Mượn "+book.getTitle())); if(i<6) audit.add(new AuditLog(++aid,returned.atTime(9,0),AuditAction.OVERDUE_STRIKE,sv(student),"Trả quá hạn")); audit.add(new AuditLog(++aid,returned.atTime(9,1),AuditAction.RETURN,sv(student),"Trả "+book.getTitle()));}
  for(int i=0;i<20;i++){int b=i<5?i+1:i+4; int student=i==0?3:i==5?2:4+i; boolean late=i<5; Book book=books.get(b-1); BookCopy copy=copies.stream().filter(c->c.getBookId()==b).findFirst().orElseThrow(); copy.setStatus(CopyStatus.BORROWED); LocalDate start=today.minusDays(late?20:3); borrows.add(new BorrowRecord(31+i,copy.getCopyId(),b,book.getTitle(),sv(student),start,start.plusDays(14),null,late?BorrowStatus.OVERDUE:BorrowStatus.BORROWING,0)); audit.add(new AuditLog(++aid,start.atTime(10,0),AuditAction.BORROW,sv(student),"Mượn "+book.getTitle()));}
  for(int i=1;i<=8;i++){Book book=books.get(i-1); String student=sv(24+(i%5)); String k=null; LocalDateTime expiry=null; if(i>5){int b=i; BookCopy c=copies.stream().filter(x->x.getBookId()==b).findFirst().orElseThrow(); c.setStatus(CopyStatus.RESERVED); k=c.getCopyId(); expiry=now.plusHours(i==6?4:30);} reservations.add(new ReservationRecord(i,i,book.getTitle(),student,now.minusHours(24),expiry,ReservationStatus.PENDING,k)); audit.add(new AuditLog(++aid,now.minusHours(24),AuditAction.RESERVE,student,"Đặt trước "+book.getTitle()));}
  for(Book b:books)b.setAvailableCopies((int)copies.stream().filter(c->c.getBookId()==b.getId()&&c.getStatus()==CopyStatus.AVAILABLE).count());
  for(int i=2;i<=28;i++)for(int j=0;j<4;j++)history.add(new SearchHistoryItem(sv(i),"",categories[i%10],now.minusDays(j)));
  s.saveUsers(users);s.saveBooks(books);s.saveCopies(copies);s.saveBorrows(borrows);s.saveReservations(reservations);s.saveAuditLogs(audit);s.saveSearchHistory(history);
  // Replace initial placeholder PDFs with matching sample PDFs from storage.
  for(int i=1;i<=5;i++)for(String suffix:new String[]{".pdf","_full.pdf","_preview.pdf"})Files.deleteIfExists(s.getEbooksDir().resolve(i+suffix));
  for(int i=1;i<=20;i++)s.getEbookBytes(i,true);
  System.out.printf("Books=%d Copies=%d Users=%d Borrows=%d Reservations=%d%n",books.size(),copies.size(),users.size(),borrows.size(),reservations.size());
 }
  static String authorFor(int id) {
    if (id < 1 || id > DEMO_AUTHORS.length) throw new IllegalArgumentException("Không có tác giả demo cho mã sách " + id);
    return DEMO_AUTHORS[id - 1];
  }
  static String sv(int i){return String.format("sv%03d",i);}
}
