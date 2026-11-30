package com.library.server.storage;

import com.library.common.model.Book;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Objects;

public class DemoAuthorBackfillTool {
  public static void main(String[] args) throws Exception {
    Path dataDir = Path.of("data");
    Path booksFile = dataDir.resolve("books.dat");
    if (!Files.exists(booksFile)) throw new IllegalStateException("Không tìm thấy " + booksFile);

    String stamp = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss-SSSSSSSSS"));
    Path backup = dataDir.resolve("books.dat.bak-" + stamp);
    Files.copy(booksFile, backup);
    System.out.println("Backup: " + backup);

    DataStorage storage = new DataStorage(dataDir);
    List<Book> books = storage.loadBooks();
    if (books.isEmpty()) throw new IllegalStateException("books.dat không có sách để cập nhật");

    int changed = 0;
    for (Book book : books) {
      String author = DemoDataSeeder.authorFor(book.getId());
      if (!Objects.equals(author, book.getAuthor())) {
        book.setAuthor(author);
        changed++;
      }
    }
    storage.saveBooks(books);
    System.out.printf("Books=%d Updated=%d Backup=%s%n", books.size(), changed, backup);
  }
}
