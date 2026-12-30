package app.saathi.documents;

import static app.saathi.core.Api.*;
import static app.saathi.core.Row.row;

import app.saathi.core.*;
import app.saathi.documents.DocumentDtos.*;
import java.io.IOException;
import java.nio.file.*;
import java.security.*;
import java.util.*;
import org.slf4j.*;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

@Service
class DocumentService {
  static final List<String> CATEGORIES = List.of("SYLLABUS", "NOTES", "PYQ", "GENERAL");
  private static final Logger log = LoggerFactory.getLogger(DocumentService.class);
  private final DocumentRepository repository;
  private final Ownership access;
  private final DocumentFiles files;
  private final Processing processing;

  private final ProjectionMapper mapper;

  DocumentService(
      ProjectionMapper mapper,
      DocumentRepository repository,
      Ownership access,
      DocumentFiles files,
      Processing processing) {
    this.repository = repository;
    this.mapper = mapper;
    this.access = access;
    this.files = files;
    this.processing = processing;
  }

  private void category(String value) {
    check(
        value != null && CATEGORIES.contains(value),
        "Invalid category. Must be one of: " + String.join(", ", CATEGORIES));
  }

  ProcessingStatus status(String user, String id) {
    return new ProcessingStatus(access.document(user, id).str("processingStatus"));
  }

  DocumentSummary upload(
      String user, String title, String exam, String category, MultipartFile file)
      throws IOException, NoSuchAlgorithmException {
    String name = DocumentFiles.filename(file);
    check(title != null && !title.isBlank(), "Please provide a title for the document");
    category(category);
    if (exam != null) access.exam(user, exam);
    byte[] bytes = file.getBytes();
    String hash = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
    Path path = files.destination(name);
    Row doc;
    try {
      Files.write(path, bytes, StandardOpenOption.CREATE_NEW);
      doc =
          repository.insertUnique(
              user,
              hash,
              row(
                  "userId",
                  user,
                  "examId",
                  exam,
                  "title",
                  title,
                  "fileName",
                  name,
                  "fileType",
                  Objects.requireNonNullElse(file.getContentType(), "application/octet-stream"),
                  "fileSize",
                  bytes.length,
                  "filePath",
                  path.toString(),
                  "fileHash",
                  hash,
                  "category",
                  category));
    } catch (RuntimeException | IOException ex) {
      Files.deleteIfExists(path);
      throw ex;
    }
    enqueue(doc.id());
    return mapper.one(doc, DocumentSummary.class);
  }

  private void enqueue(String id) {
    try {
      processing.run(id);
    } catch (org.springframework.core.task.TaskRejectedException ex) {
      repository.status(id, "FAILED");
      throw new Failure(503, "Document processing queue is full. Retry this document later.");
    }
  }

  DocumentSummary retry(String user, String id) {
    Row doc = repository.retry(user, id);
    if (doc == null)
      throw bad(
          "Only failed documents can be retried (current status: "
              + access.document(user, id).str("processingStatus")
              + ")");
    enqueue(id);
    return mapper.one(doc, DocumentSummary.class);
  }

  DocumentSummary update(String user, String id, String value) {
    check(value != null, "Nothing to update — provide a category");
    category(value);
    access.document(user, id);
    return mapper.one(repository.category(id, value), DocumentSummary.class);
  }

  List<DocumentSummary> list(String user, String exam) {
    return mapper.list(repository.list(user, exam), DocumentSummary.class);
  }

  DocumentDetail detail(String user, String id) {
    var doc = repository.get(id);
    if (!user.equals(doc.str("userId")))
      throw new Failure(403, "Not authorized to access this document");
    doc.with("downloadUrl", "/uploads/" + Path.of(doc.str("filePath")).getFileName())
        .with("extraction", repository.extraction(id));
    return mapper.one(doc, DocumentDetail.class);
  }

  void delete(String user, String id) {
    var doc = repository.delete(user, id);
    try {
      Files.deleteIfExists(files.checked(doc.str("filePath")));
    } catch (IOException | Failure ex) {
      log.warn("File cleanup skipped for document {}", id);
    }
  }

  Path download(String user, String filename) {
    var path = files.resolve(filename);
    repository.verifyOwner(user, path);
    if (!Files.isRegularFile(path)) throw missing("File not found");
    return path;
  }
}
