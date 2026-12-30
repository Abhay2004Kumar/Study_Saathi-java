package app.saathi.documents;

import app.saathi.core.*;
import java.util.List;
import org.springframework.stereotype.Repository;

@Repository
class MappingRepository {
  private final Database db;

  MappingRepository(Database db) {
    this.db = db;
  }

  List<Row> mappings(String id) {
    return db.list(
        """
            SELECT m.*,json_build_object('id',t.id,'name',t.name) topic,
            CASE WHEN c.id IS NOT NULL THEN json_build_object('id',c.id,'name',c.name) END subtopic
            FROM "ResourceTopicMapping" m JOIN "Topic" t ON t.id=m."topicId" LEFT JOIN "Subtopic" c ON c.id=m."subtopicId"
            WHERE m."documentId"=? ORDER BY m."startPage"
            """,
        id);
  }

  List<Row> questions(String id) {
    return db.list(
        "SELECT * FROM \"PyqQuestion\" WHERE \"documentId\"=? ORDER BY \"createdAt\"", id);
  }

  Row review(String user, String id, String status, boolean question) {
    String table = question ? "PyqQuestion" : "ResourceTopicMapping";
    return db.require(
        question ? "Question not found" : "Mapping not found",
        """
        UPDATE "%s" m SET status=?,"updatedAt"=now() FROM "Document" d
        WHERE m.id=? AND d.id=m."documentId" AND d."userId"=? RETURNING m.*
        """
            .formatted(table),
        status,
        id,
        user);
  }

  List<Row> resources(String user, String topic) {
    return db.list(
        """
            SELECT m.id,m."startPage",m."endPage",m.confidence,m.status,d.category,
            json_build_object('id',d.id,'title',d.title,'category',d.category,'fileName',d."fileName",'processingStatus',d."processingStatus") document,
            CASE WHEN c.id IS NOT NULL THEN json_build_object('id',c.id,'name',c.name) END subtopic
            FROM "ResourceTopicMapping" m JOIN "Document" d ON d.id=m."documentId"
            LEFT JOIN "Subtopic" c ON c.id=m."subtopicId" WHERE m."topicId"=? AND d."userId"=? ORDER BY m."startPage"
            """,
        topic,
        user);
  }

  List<Row> analysis(String user, String topic) {
    return db.list(
        """
            SELECT q.id,q."questionText",q.options,q."correctAnswer",q.year,q.confidence,q.status,
            json_build_object('id',d.id,'title',d.title) document,
            CASE WHEN c.id IS NOT NULL THEN json_build_object('id',c.id,'name',c.name) END subtopic
            FROM "PyqQuestion" q JOIN "Document" d ON d.id=q."documentId" LEFT JOIN "Subtopic" c ON c.id=q."subtopicId"
            WHERE q."topicId"=? AND q.status!='REJECTED' AND d."userId"=? ORDER BY q.year DESC,q."createdAt"
            """,
        topic,
        user);
  }

  List<Row> catalog(Row doc) {
    return db.list(
        """
            SELECT s.name subject,t.id,t.name,c.name child,c.id AS "subtopicId" FROM "Subject" s
            JOIN "Topic" t ON t."subjectId"=s.id LEFT JOIN "Subtopic" c ON c."topicId"=t.id
            WHERE s."examId"=? AND s."userId"=? ORDER BY s."orderIndex",t."orderIndex",c."orderIndex"
            """,
        doc.str("examId"),
        doc.str("userId"));
  }

  List<Row> chunks(String id) {
    return db.list(
        """
            SELECT content,metadata #>> '{loc,pageNumber}' page FROM "DocumentChunk" WHERE "documentId"=? ORDER BY "chunkIndex" LIMIT 100
            """,
        id);
  }

  Row questionsForMapping(Row doc) {
    return db.find("SELECT questions FROM \"ResourceExtraction\" WHERE \"documentId\"=?", doc.id());
  }

  @org.springframework.transaction.annotation.Transactional
  public void replace(Row doc, boolean questions, List<Row> rows) {
    String table = questions ? "PyqQuestion" : "ResourceTopicMapping";

    db.require(
        "Document not found",
        "SELECT id FROM \"Document\" WHERE id=? AND \"examId\"=? FOR UPDATE",
        doc.id(),
        doc.str("examId"));
    db.execute("DELETE FROM \"" + table + "\" WHERE \"documentId\"=?", doc.id());
    rows.forEach(r -> db.insert(table, r));
  }
}
