package app.saathi.practice;

import com.fasterxml.jackson.annotation.JsonInclude;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.time.Instant;
import java.util.List;

public final class PracticeDtos {
  private PracticeDtos() {}

  public record Review(@NotBlank String grade) {}

  public record Submission(@NotNull @Size(max = 1000) List<@Valid @NotNull Answer> answers) {}

  public record Answer(@NotBlank String questionId, String selectedAnswer) {}

  public record Flashcard(
      String id,
      String userId,
      String subjectId,
      String topicId,
      String subtopicId,
      String front,
      String back,
      String hint,
      String normalizedFront,
      List<String> sourceDocumentIds,
      double easeFactor,
      int intervalDays,
      int repetitions,
      Instant dueAt,
      Instant lastReviewedAt,
      Instant createdAt,
      Instant updatedAt) {}

  public record Quiz(
      String id,
      String title,
      String difficulty,
      String topicId,
      String subtopicId,
      Instant createdAt,
      @JsonInclude(JsonInclude.Include.NON_NULL) List<String> sourceDocumentIds,
      List<QuizQuestion> questions) {}

  public record QuizQuestion(String id, String question, List<String> options, String difficulty) {}

  public record QuizSummary(
      String id,
      String title,
      String difficulty,
      String subtopicId,
      Instant createdAt,
      long questionCount,
      LastAttempt lastAttempt) {}

  public record LastAttempt(String id, double score, Instant completedAt) {}

  public record AttemptSummary(
      String id,
      double score,
      int correctCount,
      int totalQuestions,
      Instant startedAt,
      Instant completedAt) {}

  public record Attempt(
      String id,
      String quizId,
      double score,
      int correctCount,
      int totalQuestions,
      Instant completedAt,
      List<GradedAnswer> answers) {}

  public record GradedAnswer(
      String questionId,
      String question,
      List<String> options,
      String selectedAnswer,
      String correctAnswer,
      String explanation,
      boolean isCorrect) {}
}
