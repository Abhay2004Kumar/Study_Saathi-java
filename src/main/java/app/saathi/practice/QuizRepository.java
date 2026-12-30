package app.saathi.practice;

import app.saathi.core.*;
import java.util.*;
import org.springframework.stereotype.Repository;

@Repository
class QuizRepository {
  private final Database db;

  QuizRepository(Database db) {
    this.db = db;
  }

  Row owned(String user, String id) {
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

  List<Row> answerKey(String quiz) {
    return db.list("SELECT id,\"correctAnswer\" FROM \"QuizQuestion\" WHERE \"quizId\"=?", quiz);
  }

  String saveAttempt(Row attempt, List<Row> graded) {
    var result = db.insert("QuizAttempt", attempt);
    graded.forEach(a -> db.insert("QuizAttemptAnswer", a.with("attemptId", result.id())));
    return result.id();
  }
}
