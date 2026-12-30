package app.saathi.core;

import org.springframework.stereotype.Component;

@Component
public class Ownership {
  private final Database db;

  public Ownership(Database db) {
    this.db = db;
  }

  public Row exam(String user, String exam) {
    return db.require(
        "Exam not found", "SELECT * FROM \"Exam\" WHERE id=? AND \"userId\"=?", exam, user);
  }

  public Row topic(String user, String exam, String topic) {
    exam(user, exam);
    return db.require(
        "Topic not found in this exam",
        "SELECT t.* FROM \"Topic\" t JOIN \"Subject\" s ON s.id=t.\"subjectId\" WHERE t.id=? AND s.\"examId\"=? AND s.\"userId\"=?",
        topic,
        exam,
        user);
  }

  public Row document(String user, String id) {
    return db.require(
        "Document not found", "SELECT * FROM \"Document\" WHERE id=? AND \"userId\"=?", id, user);
  }
}
