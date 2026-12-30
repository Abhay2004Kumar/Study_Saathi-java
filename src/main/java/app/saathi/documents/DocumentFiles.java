package app.saathi.documents;

import static app.saathi.core.Api.*;
import static app.saathi.core.Row.row;

import app.saathi.ai.StudyModel;
import app.saathi.core.*;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.text.PDFTextStripper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.multipart.MultipartFile;

@Component
class DocumentFiles {
  private final StudyModel ai;
  private final Path root;

  DocumentFiles(StudyModel ai, @Value("${saathi.uploads}") String directory) throws IOException {
    this.ai = ai;
    root = Files.createDirectories(Path.of(directory)).toRealPath();
  }

  static String extension(String name) {
    String ext = name.substring(Math.max(0, name.lastIndexOf('.'))).toLowerCase(Locale.ROOT);
    check(
        Set.of(".pdf", ".txt", ".md", ".jpg", ".jpeg", ".png").contains(ext),
        "Invalid file type. Only PDF, TXT, Markdown, JPG, and PNG files are allowed.");
    return ext;
  }

  static String filename(MultipartFile file) {
    check(file != null && file.getOriginalFilename() != null, "Please upload a file");
    String original = file.getOriginalFilename().replace('\\', '/');
    String name = original.substring(original.lastIndexOf('/') + 1);
    extension(name);
    return name;
  }

  Path destination(String name) {
    return root.resolve("file-" + UUID.randomUUID() + extension(name));
  }

  Path resolve(String filename) {
    return checked(root.resolve(filename).toString());
  }

  Path checked(String stored) {
    Path path = Path.of(stored).toAbsolutePath().normalize();
    if (!root.equals(path.getParent()) || Files.isSymbolicLink(path))
      throw missing("File not found");
    return path;
  }

  record Page(String content, Row metadata) {}

  List<Page> load(String name, byte[] bytes) throws IOException {
    String ext = extension(name);
    if (".pdf".equals(ext)) {
      try (var pdf = Loader.loadPDF(bytes)) {
        var pages = new ArrayList<Page>();
        var stripper = new PDFTextStripper();
        for (int i = 1; i <= pdf.getNumberOfPages(); i++) {
          stripper.setStartPage(i);
          stripper.setEndPage(i);
          pages.add(new Page(stripper.getText(pdf), row("loc", row("pageNumber", i))));
        }
        return pages;
      }
    }
    if (Set.of(".jpg", ".jpeg", ".png").contains(ext)) {
      String text = ai.transcribe(".png".equals(ext) ? "image/png" : "image/jpeg", bytes);
      return text.isBlank() ? List.of() : List.of(new Page(text, row("ocr", true, "source", name)));
    }
    return List.of(new Page(new String(bytes, StandardCharsets.UTF_8), row("source", name)));
  }

  static List<Page> split(List<Page> pages) {
    var chunks = new ArrayList<Page>();
    for (var page : pages) {
      String text = page.content().replace("\0", "");
      for (int start = 0; start < text.length(); ) {
        int end = Math.min(start + 1000, text.length());
        if (end < text.length()) {
          for (String separator : List.of("\n\n", "\n", " ")) {
            int boundary = text.lastIndexOf(separator, end);
            if (boundary > start + 500) {
              end = boundary;
              break;
            }
          }
          if (Character.isHighSurrogate(text.charAt(end - 1))) end--;
        }
        String chunk = text.substring(start, end).trim();
        if (!chunk.isEmpty()) chunks.add(new Page(chunk, page.metadata()));
        if (end >= text.length()) break;
        start = end - 200;
        if (Character.isLowSurrogate(text.charAt(start))) start++;
      }
    }
    return chunks;
  }
}
