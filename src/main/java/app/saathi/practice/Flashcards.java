package app.saathi.practice;

import static app.saathi.core.Api.*;

import app.saathi.core.*;
import app.saathi.study.Scoring;
import java.time.Clock;
import java.util.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class Flashcards {
  private final Database db;
  private final Clock clock;

  public Flashcards(Database db, Clock clock) {
    this.db = db;
    this.clock = clock;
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
        limit == 0 ? 50 : Math.max(1, Math.min(limit, 200)));
  }

  @Transactional
  public Row review(String user, String id, String grade) {
    check(
        grade != null && Set.of("AGAIN", "HARD", "GOOD", "EASY").contains(grade),
        "grade must be one of: AGAIN, HARD, GOOD, EASY");
    var card =
        db.require(
            "Flashcard not found",
            "SELECT * FROM \"Flashcard\" WHERE id=? AND \"userId\"=? FOR UPDATE",
            id,
            user);
    return db.update("Flashcard", id, Scoring.review(card, grade, clock.instant()));
  }
}
