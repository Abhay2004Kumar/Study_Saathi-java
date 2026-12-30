package app.saathi.exam;

import com.fasterxml.jackson.annotation.*;
import com.fasterxml.jackson.databind.JsonNode;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.time.Instant;
import java.util.*;

public final class ExamDtos {
  private ExamDtos() {}

  public record ExamCreate(
      @NotBlank @Size(max = 200) String name,
      @Size(max = 2000) String description,
      String examDate,
      @Positive @Max(24) Double availableHoursPerDay,
      Map<String, JsonNode> metadata,
      List<@Valid @NotNull SubjectInput> subjects) {}

  public record Syllabus(@NotNull List<@Valid @NotNull SubjectInput> subjects) {}

  interface SyllabusNode {
    String id();

    String name();

    String description();

    List<? extends SyllabusNode> children();
  }

  public record SubjectInput(
      @Pattern(regexp = "(?i)[a-f0-9]{8}(-[a-f0-9]{4}){3}-[a-f0-9]{12}") String id,
      @NotBlank @Size(max = 150) String name,
      @Size(max = 2000) String description,
      List<@Valid @NotNull TopicInput> topics)
      implements SyllabusNode {
    public List<? extends SyllabusNode> children() {
      return Objects.requireNonNullElse(topics, List.of());
    }
  }

  public record TopicInput(
      @Pattern(regexp = "(?i)[a-f0-9]{8}(-[a-f0-9]{4}){3}-[a-f0-9]{12}") String id,
      @NotBlank @Size(max = 150) String name,
      @Size(max = 2000) String description,
      List<@Valid @NotNull SubtopicInput> subtopics)
      implements SyllabusNode {
    public List<? extends SyllabusNode> children() {
      return Objects.requireNonNullElse(subtopics, List.of());
    }
  }

  public record SubtopicInput(
      @Pattern(regexp = "(?i)[a-f0-9]{8}(-[a-f0-9]{4}){3}-[a-f0-9]{12}") String id,
      @NotBlank @Size(max = 150) String name,
      @Size(max = 2000) String description)
      implements SyllabusNode {
    public List<? extends SyllabusNode> children() {
      return List.of();
    }
  }

  public record ExamDetails(
      String id,
      String userId,
      String name,
      String description,
      Instant examDate,
      Double availableHoursPerDay,
      JsonNode metadata,
      Instant createdAt,
      Instant updatedAt,
      List<Subject> subjects) {}

  public record ExamSummary(
      String id,
      String userId,
      String name,
      String description,
      Instant examDate,
      Double availableHoursPerDay,
      JsonNode metadata,
      Instant createdAt,
      Instant updatedAt,
      @JsonProperty("_count") Counts counts) {}

  public record Counts(long subjects) {}

  public record Subject(
      String id,
      String name,
      String description,
      int orderIndex,
      Instant createdAt,
      Instant updatedAt,
      String examId,
      String userId,
      List<Topic> topics) {}

  public record Topic(
      String id,
      String name,
      String description,
      int orderIndex,
      Instant createdAt,
      Instant updatedAt,
      String subjectId,
      List<Subtopic> subtopics) {}

  public record Subtopic(
      String id,
      String name,
      String description,
      int orderIndex,
      Instant createdAt,
      Instant updatedAt,
      String topicId) {}

  /** Only supplied keys invoke setters. Explicit null clears a nullable field. */
  public static final class ExamPatch implements app.saathi.core.FormRequests.Form {
    private final Map<String, Object> changes = new LinkedHashMap<>();

    @JsonSetter(nulls = Nulls.FAIL)
    public void setName(String name) {
      if (name.isBlank() || name.length() > 200) throw new IllegalArgumentException();
      changes.put("name", name.trim());
    }

    public void setDescription(String description) {
      if (description != null && description.length() > 2000) throw new IllegalArgumentException();
      changes.put("description", description);
    }

    public void setExamDate(String date) {
      changes.put("examDate", date);
    }

    public void setAvailableHoursPerDay(Double hours) {
      if (hours != null && !(hours > 0 && hours <= 24)) throw new IllegalArgumentException();
      changes.put("availableHoursPerDay", hours);
    }

    @JsonSetter(nulls = Nulls.FAIL)
    public void setMetadata(Map<String, JsonNode> metadata) {
      changes.put("metadata", metadata);
    }

    Map<String, Object> changes() {
      return Collections.unmodifiableMap(changes);
    }
  }
}
