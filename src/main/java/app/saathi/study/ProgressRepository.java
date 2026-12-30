package app.saathi.study;

import app.saathi.core.*;
import java.time.*;
import java.util.*;
import org.springframework.stereotype.Repository;

@Repository
class ProgressRepository {
  private final Database db;

  ProgressRepository(Database db) {
    this.db = db;
  }

  List<Row> topics(String user, String exam) {
    return db.list(
        """
            SELECT t.id,t.name FROM "Topic" t JOIN "Subject" s ON s.id=t."subjectId"
            WHERE s."examId"=? AND s."userId"=? ORDER BY s."orderIndex",t."orderIndex"
            """,
        exam,
        user);
  }

  List<Row> answers(String user, String exam) {
    return db.list(
        """
            SELECT q."topicId",a."completedAt",r."isCorrect" FROM "QuizAttemptAnswer" r
            JOIN "QuizAttempt" a ON r."attemptId"=a.id JOIN "Quiz" q ON q.id=a."quizId"
            JOIN "Subject" s ON s.id=q."subjectId" WHERE a."userId"=? AND s."examId"=?
            AND a."completedAt" IS NOT NULL AND q."topicId" IS NOT NULL
            """,
        user,
        exam);
  }

  List<Row> years(String user, String exam) {
    return db.list(
        """
            SELECT q."topicId",q.year FROM "PyqQuestion" q JOIN "Document" d ON d.id=q."documentId"
            WHERE d."userId"=? AND d."examId"=? AND q."topicId" IS NOT NULL AND q.status!='REJECTED'
            """,
        user,
        exam);
  }

  Row topic(String user, String exam, String name) {
    return db.find(
        "SELECT t.id,t.name FROM \"Topic\" t JOIN \"Subject\" s ON s.id=t.\"subjectId\" WHERE s.\"userId\"=? AND s.\"examId\"=? AND lower(t.name)=lower(?) LIMIT 1",
        user,
        exam,
        name);
  }
}
