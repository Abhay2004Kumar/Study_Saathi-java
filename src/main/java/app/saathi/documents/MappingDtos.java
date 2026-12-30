package app.saathi.documents;

import app.saathi.study.Scoring.Frequency;
import app.saathi.study.StudyDtos.TopicRef;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.databind.JsonNode;
import jakarta.validation.constraints.*;
import java.time.Instant;
import java.util.List;

public final class MappingDtos {
  private MappingDtos() {}

  public record ReviewStatus(
      @NotNull @Pattern(regexp = "CONFIRMED|REJECTED|PENDING_REVIEW") String status) {}

  public record Mapping(
      String id,
      String documentId,
      String topicId,
      String subtopicId,
      Integer startPage,
      Integer endPage,
      Double confidence,
      String status,
      Instant createdAt,
      @JsonInclude(JsonInclude.Include.NON_NULL) TopicRef topic,
      TopicRef subtopic) {}

  public record PaperQuestion(
      String id,
      String documentId,
      String topicId,
      String subtopicId,
      String questionText,
      String normalizedText,
      JsonNode options,
      String correctAnswer,
      Integer year,
      Double confidence,
      String status,
      Instant createdAt,
      Instant updatedAt) {}

  public record DocumentRef(
      String id, String title, String category, String fileName, String processingStatus) {}

  public record Resource(
      String id,
      Integer startPage,
      Integer endPage,
      Double confidence,
      String status,
      DocumentRef document,
      TopicRef subtopic) {}

  public record Resources(
      TopicRef topic, List<Resource> notes, List<Resource> pyqs, List<Resource> syllabus) {}

  public record Paper(String id, String title) {}

  public record AnalyzedQuestion(
      String id,
      String questionText,
      JsonNode options,
      String correctAnswer,
      Integer year,
      Double confidence,
      String status,
      Paper document,
      TopicRef subtopic) {}

  public record PaperAnalysis(
      TopicRef topic, Frequency frequency, List<AnalyzedQuestion> questions) {}
}
