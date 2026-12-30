package app.saathi.documents;

import static app.saathi.core.Row.row;
import static org.junit.jupiter.api.Assertions.*;

import app.saathi.core.Api;
import java.nio.file.Path;
import java.util.*;
import org.apache.pdfbox.pdmodel.*;
import org.apache.pdfbox.pdmodel.font.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;

class DocumentFilesTest {
  @Test
  void splitsLongTextAndKeepsMetadata() {
    var page = new DocumentFiles.Page("a".repeat(1100) + "b".repeat(300), row("source", "notes"));
    var chunks = DocumentFiles.split(List.of(page));
    assertEquals(2, chunks.size());
    assertEquals(1000, chunks.get(0).content().length());
    assertEquals("a".repeat(300) + "b".repeat(300), chunks.get(1).content());
    assertEquals(page.metadata(), chunks.get(1).metadata());
  }

  @Test
  void pdfPreservesPagesAndUploadBoundary(@TempDir Path dir) throws Exception {
    var files = new DocumentFiles(null, dir.toString());
    assertThrows(Api.Failure.class, () -> files.resolve("../outside.pdf"));
    assertThrows(Api.Failure.class, () -> DocumentFiles.extension("run.exe"));
    try (var pdf = new PDDocument();
        var bytes = new java.io.ByteArrayOutputStream()) {
      for (String word : List.of("Introduction", "Conclusion")) {
        var page = new PDPage();
        pdf.addPage(page);
        try (var stream = new PDPageContentStream(pdf, page)) {
          stream.beginText();
          stream.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA), 12);
          stream.newLineAtOffset(40, 650);
          stream.showText(word);
          stream.endText();
        }
      }
      pdf.save(bytes);
      var pages = files.load("outline.pdf", bytes.toByteArray());
      assertEquals(2, pages.size());
      assertEquals("Conclusion", pages.get(1).content().trim());
      assertEquals(row("pageNumber", 2), pages.get(1).metadata().get("loc"));
    }
  }
}
