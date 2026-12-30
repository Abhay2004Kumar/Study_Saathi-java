package app.saathi.exam;

import static app.saathi.core.Api.*;
import static java.util.stream.Collectors.groupingBy;

import app.saathi.core.*;
import java.time.*;
import java.time.format.*;
import java.util.*;

@org.springframework.stereotype.Repository
class ExamRepository {
  private final Database db;
  private final Ownership access;

  ExamRepository(Database db, Ownership access) {
    this.db = db;
    this.access = access;
  }

  List<Row> list(String user) {
    return db.list(
        """
        SELECT e.*,json_build_object('subjects',(SELECT count(*) FROM "Subject" s WHERE s."examId"=e.id)) AS "_count"
        FROM "Exam" e WHERE e."userId"=? ORDER BY e."createdAt" DESC
        """,
        user);
  }

  public Row get(String user, String exam) {
    Row root = access.exam(user, exam);
    var subjects =
        db.list("SELECT * FROM \"Subject\" WHERE \"examId\"=? ORDER BY \"orderIndex\"", exam);
    var topics =
        db.list(
            "SELECT t.* FROM \"Topic\" t JOIN \"Subject\" s ON s.id=t.\"subjectId\" WHERE s.\"examId\"=? ORDER BY t.\"orderIndex\"",
            exam);
    var children =
        db
            .list(
                """
                SELECT c.* FROM "Subtopic" c JOIN "Topic" t ON c."topicId"=t.id
                JOIN "Subject" s ON s.id=t."subjectId" WHERE s."examId"=? ORDER BY c."orderIndex"
                """,
                exam)
            .stream()
            .collect(groupingBy(c -> c.str("topicId")));
    topics.forEach(t -> t.put("subtopics", children.getOrDefault(t.id(), List.of())));
    var bySubject = topics.stream().collect(groupingBy(t -> t.str("subjectId")));
    subjects.forEach(s -> s.put("topics", bySubject.getOrDefault(s.id(), List.of())));
    return root.with("subjects", subjects);
  }

  String create(Row data) {
    return db.insert("Exam", data).id();
  }

  void update(String id, Row data) {
    db.update("Exam", id, data);
  }

  void delete(String id) {
    db.execute("DELETE FROM \"Exam\" WHERE id=?", id);
  }

  void lock(String user, String id) {
    db.require(
        "Exam not found",
        "SELECT id FROM \"Exam\" WHERE id=? AND \"userId\"=? FOR UPDATE",
        id,
        user);
  }

  enum Level {
    SUBJECT("Subject", "examId"),
    TOPIC("Topic", "subjectId"),
    SUBTOPIC("Subtopic", "topicId");
    private final String table, parent;

    Level(String table, String parent) {
      this.table = table;
      this.parent = parent;
    }
  }

  List<Row> siblings(Level level, String parent) {
    return db.list(
        "SELECT id,name FROM \"" + level.table + "\" WHERE \"" + level.parent + "\"=?", parent);
  }

  void reserveNames(Level level, String parent) {
    db.execute(
        "UPDATE \"" + level.table + "\" SET name=?||id WHERE \"" + level.parent + "\"=?",
        UUID.randomUUID().toString(),
        parent);
  }

  Row save(Level level, String user, String parent, Row existing, Row values) {
    if (existing != null) return db.update(level.table, existing.id(), values);
    values.put(level.parent, parent);
    if (level == Level.SUBJECT) values.put("userId", user);
    return db.insert(level.table, values);
  }

  void remove(Level level, String id) {
    db.execute("DELETE FROM \"" + level.table + "\" WHERE id=?", id);
  }
}
