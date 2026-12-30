package app.saathi.practice;

import app.saathi.core.*;
import java.time.*;
import java.util.*;
import org.springframework.stereotype.Repository;

@Repository
class FlashcardRepository {
  private final Database db;

  FlashcardRepository(Database db) {
    this.db = db;
  }

  List<Row> list(String user, String topic) {
    return db.list(
        "SELECT * FROM \"Flashcard\" WHERE \"userId\"=? AND \"topicId\"=? ORDER BY \"createdAt\"",
        user,
        topic);
  }

  public List<Row> due(String user, String exam, int limit) {
    return db.list(
        """
        SELECT f.* FROM "Flashcard" f JOIN "Topic" t ON t.id=f."topicId" JOIN "Subject" s ON s.id=t."subjectId"
        WHERE f."userId"=? AND s."examId"=? AND f."dueAt"<=now() ORDER BY f."dueAt" LIMIT ?
        """,
        user,
        exam,
        limit);
  }

  Row lock(String user, String id) {
    return db.require(
        "Flashcard not found",
        "SELECT * FROM \"Flashcard\" WHERE id=? AND \"userId\"=? FOR UPDATE",
        id,
        user);
  }

  Row update(String id, Row values) {
    return db.update("Flashcard", id, values);
  }
}
