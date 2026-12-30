package app.saathi.documents;

import static app.saathi.core.Api.*;
import static app.saathi.core.Row.row;

import app.saathi.core.*;
import app.saathi.study.ProgressService;
import java.util.*;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api")
class MappingController {
  private final Database db;
  private final Ownership access;
  private final MappingService service;
  private final ProgressService progress;

  MappingController(
      Database db, Ownership access, MappingService service, ProgressService progress) {
    this.db = db;
    this.access = access;
    this.service = service;
    this.progress = progress;
  }

  @PostMapping("/documents/{id}/map-topics")
  Row map(@RequestAttribute String user, @PathVariable String id) {
    service.map(access.document(user, id), false);
    return mappings(user, id);
  }

  @PostMapping("/documents/{id}/analyze-pyq")
  Row analyze(@RequestAttribute String user, @PathVariable String id) {
    service.map(access.document(user, id), true);
    return questions(user, id);
  }

  @GetMapping("/documents/{id}/mappings")
  Row mappings(@RequestAttribute String user, @PathVariable String id) {
    access.document(user, id);
    var mappings =
        db.list(
            """
            SELECT m.*,json_build_object('id',t.id,'name',t.name) topic,
            CASE WHEN c.id IS NOT NULL THEN json_build_object('id',c.id,'name',c.name) END subtopic
            FROM "ResourceTopicMapping" m JOIN "Topic" t ON t.id=m."topicId" LEFT JOIN "Subtopic" c ON c.id=m."subtopicId"
            WHERE m."documentId"=? ORDER BY m."startPage"
            """,
            id);
    mappings.forEach(m -> m.remove("updatedAt"));
    return ok(mappings);
  }

  @GetMapping("/documents/{id}/questions")
  Row questions(@RequestAttribute String user, @PathVariable String id) {
    access.document(user, id);
    return ok(
        db.list("SELECT * FROM \"PyqQuestion\" WHERE \"documentId\"=? ORDER BY \"createdAt\"", id));
  }

  @PatchMapping("/mappings/{id}")
  Row mapping(@RequestAttribute String user, @PathVariable String id, @RequestBody Row body) {
    var result = review(user, id, body.str("status"), false);
    result.remove("updatedAt");
    return ok(result);
  }

  @PatchMapping("/pyq-questions/{id}")
  Row question(@RequestAttribute String user, @PathVariable String id, @RequestBody Row body) {
    return ok(review(user, id, body.str("status"), true));
  }

  private Row review(String user, String id, String status, boolean question) {
    check(
        status != null && Set.of("CONFIRMED", "REJECTED", "PENDING_REVIEW").contains(status),
        "Status must be one of: CONFIRMED, REJECTED, PENDING_REVIEW");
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

  @GetMapping("/exams/{id}/topics/{topic}/resources")
  Row resources(
      @RequestAttribute String user, @PathVariable String id, @PathVariable String topic) {
    Row owned = access.topic(user, id, topic);
    var resources =
        db.list(
            """
            SELECT m.id,m."startPage",m."endPage",m.confidence,m.status,d.category,
            json_build_object('id',d.id,'title',d.title,'category',d.category,'fileName',d."fileName",'processingStatus',d."processingStatus") document,
            CASE WHEN c.id IS NOT NULL THEN json_build_object('id',c.id,'name',c.name) END subtopic
            FROM "ResourceTopicMapping" m JOIN "Document" d ON d.id=m."documentId"
            LEFT JOIN "Subtopic" c ON c.id=m."subtopicId" WHERE m."topicId"=? AND d."userId"=? ORDER BY m."startPage"
            """,
            topic,
            user);
    var notes = new ArrayList<Row>();
    var pyqs = new ArrayList<Row>();
    var syllabus = new ArrayList<Row>();
    for (Row m : resources) {
      switch ((String) m.remove("category")) {
        case "SYLLABUS" -> syllabus.add(m);
        case "PYQ" -> pyqs.add(m);
        default -> notes.add(m);
      }
    }
    return ok(
        row("topic", owned.only("id", "name"), "notes", notes, "pyqs", pyqs, "syllabus", syllabus));
  }

  @GetMapping("/exams/{id}/topics/{topic}/pyq-analysis")
  Row analysis(@RequestAttribute String user, @PathVariable String id, @PathVariable String topic) {
    Row owned = access.topic(user, id, topic);
    var questions =
        db.list(
            """
            SELECT q.id,q."questionText",q.options,q."correctAnswer",q.year,q.confidence,q.status,
            json_build_object('id',d.id,'title',d.title) document,
            CASE WHEN c.id IS NOT NULL THEN json_build_object('id',c.id,'name',c.name) END subtopic
            FROM "PyqQuestion" q JOIN "Document" d ON d.id=q."documentId" LEFT JOIN "Subtopic" c ON c.id=q."subtopicId"
            WHERE q."topicId"=? AND q.status!='REJECTED' AND d."userId"=? ORDER BY q.year DESC,q."createdAt"
            """,
            topic,
            user);
    return ok(
        row(
            "topic",
            owned.only("id", "name"),
            "frequency",
            progress.importance(user, id, topic),
            "questions",
            questions));
  }
}
