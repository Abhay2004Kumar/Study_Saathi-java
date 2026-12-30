package app.saathi.documents;

import static app.saathi.core.Api.*;
import static app.saathi.core.Row.row;

import app.saathi.core.*;
import java.io.IOException;
import java.nio.file.*;
import java.security.*;
import java.util.*;
import org.slf4j.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.multipart.MultipartFile;

@Service
class DocumentService {
  static final List<String> CATEGORIES = List.of("SYLLABUS", "NOTES", "PYQ", "GENERAL");
  private static final Logger log = LoggerFactory.getLogger(DocumentService.class);
  private final Database db;
  private final TransactionTemplate tx;
  private final Ownership access;
  private final DocumentFiles files;
  private final Processing processing;

  DocumentService(
      Database db,
      TransactionTemplate tx,
      Ownership access,
      DocumentFiles files,
      Processing processing) {
    this.db = db;
    this.tx = tx;
    this.access = access;
    this.files = files;
    this.processing = processing;
  }

  private void category(String value) {
    check(
        value != null && CATEGORIES.contains(value),
        "Invalid category. Must be one of: " + String.join(", ", CATEGORIES));
  }

  static Row summary(Row d) {
    return d.only(
        "id",
        "title",
        "fileName",
        "fileType",
        "fileSize",
        "examId",
        "category",
        "aiCategory",
        "classificationConfidence",
        "pageCount",
        "processingStatus",
        "createdAt",
        "updatedAt");
  }

  Row upload(String user, String title, String exam, String category, MultipartFile file)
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
          tx.execute(
              status -> {
                // Serialize concurrent uploads for the same account so the duplicate check is
                // atomic.
                db.require("User not found", "SELECT id FROM \"User\" WHERE id=? FOR UPDATE", user);
                Row duplicate =
                    db.find(
                        "SELECT title FROM \"Document\" WHERE \"userId\"=? AND \"fileHash\"=?",
                        user,
                        hash);
                if (duplicate != null)
                  throw new Failure(
                      409,
                      "This exact file was already uploaded as \"" + duplicate.str("title") + "\"");
                return db.insert(
                    "Document",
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
                        Objects.requireNonNullElse(
                            file.getContentType(), "application/octet-stream"),
                        "fileSize",
                        bytes.length,
                        "filePath",
                        path.toString(),
                        "fileHash",
                        hash,
                        "category",
                        category));
              });
    } catch (RuntimeException | IOException ex) {
      Files.deleteIfExists(path);
      throw ex;
    }
    enqueue(doc.id());
    return summary(doc);
  }

  private void enqueue(String id) {
    try {
      processing.run(id);
    } catch (org.springframework.core.task.TaskRejectedException ex) {
      db.update("Document", id, row("processingStatus", "FAILED"));
      throw new Failure(503, "Document processing queue is full. Retry this document later.");
    }
  }

  Row retry(String user, String id) {
    Row doc =
        db.find(
            """
            UPDATE "Document" SET "processingStatus"='UPLOADED',"updatedAt"=now()
            WHERE id=? AND "userId"=? AND "processingStatus"='FAILED' RETURNING *
            """,
            id,
            user);
    if (doc == null)
      throw bad(
          "Only failed documents can be retried (current status: "
              + access.document(user, id).str("processingStatus")
              + ")");
    enqueue(id);
    return summary(doc);
  }

  Row update(String user, String id, String value) {
    check(value != null, "Nothing to update — provide a category");
    category(value);
    access.document(user, id);
    return summary(db.update("Document", id, row("category", value)));
  }

  List<Row> list(String user, String exam) {
    return db
        .list(
            "SELECT * FROM \"Document\" WHERE \"userId\"=? AND (?::text IS NULL OR \"examId\"=?) ORDER BY \"createdAt\" DESC",
            user,
            exam,
            exam)
        .stream()
        .map(DocumentService::summary)
        .toList();
  }

  Row detail(String user, String id) {
    var doc = db.require("Document not found", "SELECT * FROM \"Document\" WHERE id=?", id);
    if (!user.equals(doc.str("userId")))
      throw new Failure(403, "Not authorized to access this document");
    return doc.with(
        "extraction", db.find("SELECT * FROM \"ResourceExtraction\" WHERE \"documentId\"=?", id));
  }

  void delete(String user, String id) {
    var doc =
        db.require(
            "Document not found",
            "DELETE FROM \"Document\" WHERE id=? AND \"userId\"=? RETURNING \"filePath\"",
            id,
            user);
    try {
      Files.deleteIfExists(files.checked(doc.str("filePath")));
    } catch (IOException | Failure ex) {
      log.warn("File cleanup skipped for document {}", id);
    }
  }

  Path download(String user, String filename) {
    var path = files.resolve(filename);
    db.require(
        "File not found",
        "SELECT id FROM \"Document\" WHERE \"userId\"=? AND \"filePath\"=?",
        user,
        path.toString());
    if (!Files.isRegularFile(path)) throw missing("File not found");
    return path;
  }
}
