package app.saathi.study;

import static app.saathi.core.Api.*;
import static app.saathi.study.Scoring.*;

import app.saathi.core.*;
import java.time.*;
import java.util.*;
import org.springframework.stereotype.Service;

@Service
public class ProgressService {
  private final Database db;
  private final Clock clock;

  public ProgressService(Database db, Clock clock) {
    this.db = db;
    this.clock = clock;
  }

  public record Progress(Row topic, Mastery mastery) {}

  public List<Progress> overview(String user, String exam) {
    var topics =
        db.list(
            """
            SELECT t.id,t.name FROM "Topic" t JOIN "Subject" s ON s.id=t."subjectId"
            WHERE s."examId"=? AND s."userId"=? ORDER BY s."orderIndex",t."orderIndex"
            """,
            exam,
            user);
    var answers =
        db.list(
            """
            SELECT q."topicId",a."completedAt",r."isCorrect" FROM "QuizAttemptAnswer" r
            JOIN "QuizAttempt" a ON r."attemptId"=a.id JOIN "Quiz" q ON q.id=a."quizId"
            JOIN "Subject" s ON s.id=q."subjectId" WHERE a."userId"=? AND s."examId"=?
            AND a."completedAt" IS NOT NULL AND q."topicId" IS NOT NULL
            """,
            user,
            exam);
    Map<String, List<Answer>> grouped = new HashMap<>();
    for (var a : answers)
      grouped
          .computeIfAbsent(a.str("topicId"), k -> new ArrayList<>())
          .add(new Answer((boolean) a.get("isCorrect"), a.instant("completedAt")));
    Instant now = clock.instant();
    return topics.stream()
        .map(t -> new Progress(t, mastery(grouped.getOrDefault(t.id(), List.of()), now)))
        .sorted(Comparator.comparingDouble(p -> p.mastery().score()))
        .toList();
  }

  public Map<String, Frequency> frequencies(String user, String exam) {
    var years =
        db.list(
            """
            SELECT q."topicId",q.year FROM "PyqQuestion" q JOIN "Document" d ON d.id=q."documentId"
            WHERE d."userId"=? AND d."examId"=? AND q."topicId" IS NOT NULL AND q.status!='REJECTED'
            """,
            user,
            exam);
    Map<String, List<Integer>> grouped = new HashMap<>();
    for (Row q : years)
      grouped
          .computeIfAbsent(q.str("topicId"), k -> new ArrayList<>())
          .add((Integer) q.get("year"));
    Map<String, Frequency> result = new HashMap<>();
    grouped.forEach((k, v) -> result.put(k, frequency(v, Year.now(clock).getValue())));
    return result;
  }

  public Frequency importance(String user, String exam, String topic) {
    return frequencies(user, exam)
        .getOrDefault(topic, frequency(List.of(), Year.now(clock).getValue()));
  }
}
