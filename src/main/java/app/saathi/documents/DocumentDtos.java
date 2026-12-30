package app.saathi.documents;

import com.fasterxml.jackson.databind.JsonNode;
import jakarta.validation.constraints.*;
import java.time.Instant;
import java.util.List;

public final class DocumentDtos {
  private DocumentDtos() {}

  public record CategoryUpdate(@NotBlank String category) {}

  public record ProcessingStatus(String status) {}

  public record SyllabusText(@NotBlank @Size(max = 50000) String text) {}

  public record Outline(List<OutlineSubject> subjects) {}

  public record OutlineSubject(String name, List<OutlineTopic> topics) {}

  public record OutlineTopic(String name, List<OutlineSubtopic> subtopics) {}

  public record OutlineSubtopic(String name) {}

  public record DocumentSummary(
      String id,
      String title,
      String fileName,
      String fileType,
      int fileSize,
      String examId,
      String category,
      String aiCategory,
      Double classificationConfidence,
      Integer pageCount,
      String processingStatus,
      Instant createdAt,
      Instant updatedAt) {}

  public record DocumentDetail(
      String id,
      String title,
      String fileName,
      String fileType,
      int fileSize,
      String examId,
      String category,
      String aiCategory,
      Double classificationConfidence,
      Integer pageCount,
      String processingStatus,
      Instant createdAt,
      Instant updatedAt,
      String userId,
      String downloadUrl,
      ExtractionDetails extraction) {}

  public record ExtractionDetails(
      String id,
      String documentId,
      String resourceType,
      String summary,
      JsonNode topics,
      JsonNode questions,
      Double confidence,
      Instant createdAt,
      Instant updatedAt) {}
}
