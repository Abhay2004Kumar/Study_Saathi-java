package app.saathi.documents;

import static app.saathi.core.Row.row;

import app.saathi.core.*;
import java.time.*;
import java.util.*;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

@Repository
class DocumentRepository {
  private final Database db;
  private final com.fasterxml.jackson.databind.ObjectMapper json;

  DocumentRepository(Database db, com.fasterxml.jackson.databind.ObjectMapper json) {
    this.db = db;
    this.json = json;
  }

  @Transactional
  public Row insertUnique(String user, String hash, Row values) {
    // Serialize concurrent uploads for the same account so the duplicate check is
    // atomic.
    db.require("User not found", "SELECT id FROM \"User\" WHERE id=? FOR UPDATE", user);
    Row duplicate =
        db.find("SELECT title FROM \"Document\" WHERE \"userId\"=? AND \"fileHash\"=?", user, hash);
    if (duplicate != null)
      throw new app.saathi.core.Api.Failure(
          409, "This exact file was already uploaded as \"" + duplicate.str("title") + "\"");

    return db.insert("Document", values);
  }

  Row get(String id) {
    return db.require("Document not found", "SELECT * FROM \"Document\" WHERE id=?", id);
  }

  Row extraction(String id) {
    return db.find("SELECT * FROM \"ResourceExtraction\" WHERE \"documentId\"=?", id);
  }

  Row retry(String user, String id) {
    return db.find(
        """
            UPDATE "Document" SET "processingStatus"='UPLOADED',"updatedAt"=now()
            WHERE id=? AND "userId"=? AND "processingStatus"='FAILED' RETURNING *
            """,
        id,
        user);
  }

  Row category(String id, String category) {
    return db.update("Document", id, row("category", category));
  }

  List<Row> list(String user, String exam) {
    return db.list(
        "SELECT * FROM \"Document\" WHERE \"userId\"=? AND (?::text IS NULL OR \"examId\"=?) ORDER BY \"createdAt\" DESC",
        user,
        exam,
        exam);
  }

  Row delete(String user, String id) {
    return db.require(
        "Document not found",
        "DELETE FROM \"Document\" WHERE id=? AND \"userId\"=? RETURNING \"filePath\"",
        id,
        user);
  }

  void verifyOwner(String user, java.nio.file.Path path) {
    db.require(
        "File not found",
        "SELECT id FROM \"Document\" WHERE \"userId\"=? AND \"filePath\"=?",
        user,
        path.toString());
  }

  Row claim(String id) {
    return db.find(
        """
            UPDATE "Document" SET "processingStatus"='PROCESSING',"updatedAt"=now()
            WHERE id=? AND "processingStatus"='UPLOADED' RETURNING *
            """,
        id);
  }

  void updatePages(String id, int pages) {
    db.update("Document", id, row("pageCount", pages));
  }

  void resetChunks(String id) {
    db.execute("DELETE FROM \"DocumentChunk\" WHERE \"documentId\"=?", id);
  }

  @Transactional
  public void saveExtraction(Row doc, Row fields) {
    db.update(
        "Document",
        doc.id(),
        row(
            "aiCategory",
            fields.get("resourceType"),
            "classificationConfidence",
            fields.get("confidence")));
    var old = db.find("SELECT id FROM \"ResourceExtraction\" WHERE \"documentId\"=?", doc.id());
    if (old == null) db.insert("ResourceExtraction", fields);
    else db.update("ResourceExtraction", old.id(), fields);
  }

  @Transactional
  public void store(String id, int offset, List<DocumentFiles.Page> batch, List<String> vectors) {
    for (int i = 0; i < batch.size(); i++) {
      var page = batch.get(i);
      db.execute(
          """
                INSERT INTO "DocumentChunk" (id,"documentId",content,"chunkIndex",metadata,embedding) VALUES (?,?,?,?,?::jsonb,?::vector)
                """,
          UUID.randomUUID().toString(),
          id,
          page.content(),
          offset + i,
          json.valueToTree(page.metadata()).toString(),
          vectors.isEmpty() ? null : vectors.get(i));
    }
  }

  void status(String id, String state) {
    db.execute(
        "UPDATE \"Document\" SET \"processingStatus\"=?,\"updatedAt\"=now() WHERE id=?", state, id);
  }
}
