package app.saathi.documents;

import static app.saathi.core.Api.*;
import static app.saathi.core.Row.row;

import app.saathi.core.*;
import java.util.*;
import org.springframework.core.io.FileSystemResource;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

@RestController
class DocumentController {
  private final DocumentService documents;
  private final Ownership access;
  private final DocumentFiles files;
  private final Extraction extraction;

  DocumentController(
      DocumentService documents, Ownership access, DocumentFiles files, Extraction extraction) {
    this.documents = documents;
    this.access = access;
    this.files = files;
    this.extraction = extraction;
  }

  @PostMapping("/api/documents")
  @ResponseStatus(HttpStatus.CREATED)
  Row upload(
      @RequestAttribute String user,
      @RequestParam(required = false) MultipartFile file,
      @RequestParam(required = false) String title,
      @RequestParam(required = false) String examId,
      @RequestParam(defaultValue = "GENERAL") String category)
      throws Exception {
    return ok(
        documents.upload(
            user, title, examId == null || examId.isBlank() ? null : examId, category, file));
  }

  @GetMapping("/api/documents")
  Row list(@RequestAttribute String user, @RequestParam(required = false) String examId) {
    return ok(documents.list(user, examId == null || examId.isBlank() ? null : examId));
  }

  @GetMapping("/api/documents/{id}")
  Row detail(@RequestAttribute String user, @PathVariable String id) {
    return ok(documents.detail(user, id));
  }

  @PatchMapping("/api/documents/{id}")
  Row update(@RequestAttribute String user, @PathVariable String id, @RequestBody Row body) {
    return ok(documents.update(user, id, body.str("category")));
  }

  @GetMapping("/api/documents/{id}/status")
  Row status(@RequestAttribute String user, @PathVariable String id) {
    return ok(row("status", access.document(user, id).str("processingStatus")));
  }

  @PostMapping("/api/documents/{id}/retry")
  Row retry(@RequestAttribute String user, @PathVariable String id) {
    return ok(documents.retry(user, id));
  }

  @DeleteMapping("/api/documents/{id}")
  Row delete(@RequestAttribute String user, @PathVariable String id) {
    documents.delete(user, id);
    return message("Document deleted successfully");
  }

  @GetMapping("/uploads/{filename}")
  ResponseEntity<FileSystemResource> download(
      @RequestAttribute String user, @PathVariable String filename) {
    return ResponseEntity.ok()
        .contentType(MediaType.APPLICATION_OCTET_STREAM)
        .header("Content-Disposition", "attachment")
        .body(new FileSystemResource(documents.download(user, filename)));
  }

  @PostMapping(value = "/api/exams/syllabus/extract", consumes = "application/json")
  Row text(@RequestBody Row body) {
    String text = body.str("text");
    check(text == null || text.length() <= 50000, "Syllabus text too long");
    return ok(extraction.syllabus(text));
  }

  @PostMapping(
      value = "/api/exams/syllabus/extract",
      consumes = {"multipart/form-data", "application/x-www-form-urlencoded"})
  Row file(
      @RequestParam(required = false) MultipartFile file,
      @RequestParam(required = false) String text)
      throws java.io.IOException {
    if (file == null) return text(row("text", text));
    var pages = files.load(DocumentFiles.filename(file), file.getBytes());
    return ok(
        extraction.syllabus(
            pages.stream()
                .map(DocumentFiles.Page::content)
                .collect(java.util.stream.Collectors.joining("\n\n"))));
  }
}
