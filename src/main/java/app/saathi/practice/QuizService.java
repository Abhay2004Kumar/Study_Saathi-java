package app.saathi.practice;

import static app.saathi.core.Api.*;
import static app.saathi.core.Row.row;

import app.saathi.core.*;
import java.time.Clock;
import java.util.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
class QuizService {
  private final Database db;
  private final Clock clock;

  QuizService(Database db, Clock clock) {
    this.db = db;
    this.clock = clock;
  }

  private Row owned(String user, String id) {
    return db.require(
        "Quiz not found", "SELECT * FROM \"Quiz\" WHERE id=? AND \"userId\"=?", id, user);
  }

  List<Row> list(String user, String topic) {
    return db.list(
        """
        SELECT q.id,q.title,q.difficulty,q."subtopicId",q."createdAt",
        (SELECT count(*) FROM "QuizQuestion" w WHERE w."quizId"=q.id) AS "questionCount",
        (SELECT json_build_object('id',a.id,'score',a.score,'completedAt',to_char(a."completedAt",'YYYY-MM-DD"T"HH24:MI:SS.MS"Z"'))
        FROM "QuizAttempt" a WHERE a."quizId"=q.id AND a."userId"=q."userId" ORDER BY a."completedAt" DESC LIMIT 1) AS "lastAttempt"
        FROM "Quiz" q WHERE q."userId"=? AND q."topicId"=? ORDER BY q."createdAt" DESC
        """,
        user,
        topic);
  }

  Row quiz(String user, String id) {
    var quiz =
        owned(user, id).only("id", "title", "difficulty", "topicId", "subtopicId", "createdAt");
    return quiz.with(
        "questions",
        db.list(
            "SELECT id,question,options,difficulty FROM \"QuizQuestion\" WHERE \"quizId\"=?", id));
  }

  List<Row> attempts(String user, String quiz) {
    owned(user, quiz);
    return db.list(
        "SELECT id,score,\"correctCount\",\"totalQuestions\",\"startedAt\",\"completedAt\" FROM \"QuizAttempt\" WHERE \"quizId\"=? AND \"userId\"=? ORDER BY \"completedAt\" DESC",
        quiz,
        user);
  }

  Row attempt(String user, String quiz, String id) {
    var attempt =
        db.require(
            "Attempt not found",
            "SELECT id,\"quizId\",score,\"correctCount\",\"totalQuestions\",\"completedAt\" FROM \"QuizAttempt\" WHERE id=? AND \"quizId\"=? AND \"userId\"=?",
            id,
            quiz,
            user);
    return attempt.with(
        "answers",
        db.list(
            """
            SELECT a."questionId",q.question,q.options,a."selectedAnswer",q."correctAnswer",q.explanation,a."isCorrect"
            FROM "QuizAttemptAnswer" a JOIN "QuizQuestion" q ON q.id=a."questionId" WHERE a."attemptId"=?
            """,
            id));
  }

  record Answer(String questionId, String selectedAnswer) {}

  @Transactional
  public Row submit(String user, String quiz, List<Answer> answers) {
    check(answers != null, "answers must be an array of { questionId, selectedAnswer }");
    owned(user, quiz);
    Map<String, String> selected = new HashMap<>();
    for (Answer a : answers)
      if (a != null && a.questionId() != null) selected.put(a.questionId(), a.selectedAnswer());
    var questions =
        db.list("SELECT id,\"correctAnswer\" FROM \"QuizQuestion\" WHERE \"quizId\"=?", quiz);
    int correct = 0;
    var graded = new ArrayList<Row>();
    for (var q : questions) {
      String choice = selected.get(q.id());
      boolean right = choice != null && choice.equals(q.str("correctAnswer"));
      if (right) correct++;
      graded.add(row("questionId", q.id(), "selectedAnswer", choice, "isCorrect", right));
    }
    double score =
        graded.isEmpty() ? 0 : Math.round((double) correct / graded.size() * 10000) / 100.0;
    var result =
        db.insert(
            "QuizAttempt",
            row(
                "userId",
                user,
                "quizId",
                quiz,
                "score",
                score,
                "correctCount",
                correct,
                "totalQuestions",
                graded.size(),
                "completedAt",
                clock.instant()));
    graded.forEach(a -> db.insert("QuizAttemptAnswer", a.with("attemptId", result.id())));
    return attempt(user, quiz, result.id());
  }
}
