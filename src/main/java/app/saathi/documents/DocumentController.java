package app.saathi.documents;

import static app.saathi.core.Api.*;

import app.saathi.auth.CurrentUser;
import app.saathi.core.*;
import app.saathi.documents.DocumentDtos.*;
import jakarta.validation.Valid;
import java.util.*;
import java.util.List;
import org.springframework.core.io.FileSystemResource;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

@RestController
class DocumentController {
  private final DocumentService documents;
  private final DocumentFiles files;
  private final Extraction extraction;

  DocumentController(DocumentService documents, DocumentFiles files, Extraction extraction) {

    this.documents = documents;
    this.files = files;
    this.extraction = extraction;
  }

  @PostMapping("/api/documents")
  @ResponseStatus(HttpStatus.CREATED)
  Response<DocumentSummary> upload(
      @CurrentUser String user,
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
  Response<List<DocumentSummary>> list(
      @CurrentUser String user, @RequestParam(required = false) String examId) {
    return ok(documents.list(user, examId == null || examId.isBlank() ? null : examId));
  }

  @GetMapping("/api/documents/{id}")
  Response<DocumentDetail> detail(@CurrentUser String user, @PathVariable String id) {
    return ok(documents.detail(user, id));
  }

  @PatchMapping("/api/documents/{id}")
  Response<DocumentSummary> update(
      @CurrentUser String user, @PathVariable String id, @Valid @RequestBody CategoryUpdate body) {
    return ok(documents.update(user, id, body.category()));
  }

  @GetMapping("/api/documents/{id}/status")
  Response<ProcessingStatus> status(@CurrentUser String user, @PathVariable String id) {
    return ok(documents.status(user, id));
  }

  @PostMapping("/api/documents/{id}/retry")
  Response<DocumentSummary> retry(@CurrentUser String user, @PathVariable String id) {
    return ok(documents.retry(user, id));
  }

  @DeleteMapping("/api/documents/{id}")
  Message delete(@CurrentUser String user, @PathVariable String id) {
    documents.delete(user, id);
    return message("Document deleted successfully");
  }

  @GetMapping("/uploads/{filename}")
  ResponseEntity<FileSystemResource> download(
      @CurrentUser String user, @PathVariable String filename) {
    return ResponseEntity.ok()
        .contentType(MediaType.APPLICATION_OCTET_STREAM)
        .header("Content-Disposition", "attachment")
        .body(new FileSystemResource(documents.download(user, filename)));
  }

  @PostMapping(value = "/api/exams/syllabus/extract", consumes = "application/json")
  Response<Outline> text(@Valid @RequestBody SyllabusText body) {
    String text = body.text();
    check(text == null || text.length() <= 50000, "Syllabus text too long");
    return ok(extraction.outline(text));
  }

  @PostMapping(
      value = "/api/exams/syllabus/extract",
      consumes = {"multipart/form-data", "application/x-www-form-urlencoded"})
  Response<Outline> file(
      @RequestParam(required = false) MultipartFile file,
      @RequestParam(required = false) String text)
      throws java.io.IOException {
    if (file == null) return text(new SyllabusText(text));
    var pages = files.load(DocumentFiles.filename(file), file.getBytes());
    return ok(
        extraction.outline(
            pages.stream()
                .map(DocumentFiles.Page::content)
                .collect(java.util.stream.Collectors.joining("\n\n"))));
  }
}
