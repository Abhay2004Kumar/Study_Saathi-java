package app.saathi.practice;

import static app.saathi.core.Api.*;
import static app.saathi.core.Row.row;

import app.saathi.core.*;
import app.saathi.practice.PracticeDtos.*;
import java.time.Clock;
import java.util.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
class QuizService {
  private final QuizRepository quizzes;
  private final Clock clock;

  private final ProjectionMapper mapper;

  QuizService(ProjectionMapper mapper, QuizRepository quizzes, Clock clock) {
    this.mapper = mapper;
    this.quizzes = quizzes;
    this.clock = clock;
  }

  List<QuizSummary> list(String user, String topic) {
    return mapper.list(quizzes.list(user, topic), QuizSummary.class);
  }

  Quiz quiz(String user, String id) {
    return mapper.one(quizzes.quiz(user, id), Quiz.class);
  }

  List<AttemptSummary> attempts(String user, String id) {
    return mapper.list(quizzes.attempts(user, id), AttemptSummary.class);
  }

  Attempt attempt(String user, String id, String attempt) {
    return mapper.one(quizzes.attempt(user, id, attempt), Attempt.class);
  }

  @Transactional
  public Attempt submit(String user, String quiz, List<Answer> answers) {
    check(answers != null, "answers must be an array of { questionId, selectedAnswer }");
    quizzes.owned(user, quiz);
    Map<String, String> selected = new HashMap<>();
    for (Answer a : answers)
      if (a != null && a.questionId() != null) selected.put(a.questionId(), a.selectedAnswer());
    var questions = quizzes.answerKey(quiz);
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
        quizzes.saveAttempt(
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
                clock.instant()),
            graded);
    return attempt(user, quiz, result);
  }
}
