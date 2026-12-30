package app.saathi.study;

import com.fasterxml.jackson.annotation.JsonInclude;
import jakarta.validation.constraints.NotNull;
import java.time.Instant;
import java.util.List;

public final class StudyDtos {
  private StudyDtos() {}

  public record Completion(@NotNull Boolean completed) {}

  public record TopicRef(String id, String name) {}

  public record PlanSession(
      String id,
      String planId,
      Instant date,
      String topicId,
      String subtopicId,
      int durationMinutes,
      double priorityScore,
      String reason,
      boolean completed,
      Instant completedAt,
      Instant createdAt,
      @JsonInclude(JsonInclude.Include.NON_NULL) TopicRef topic) {}

  public record StudyPlan(
      String id,
      String examId,
      String userId,
      Instant startDate,
      Instant endDate,
      Instant generatedAt,
      List<PlanSession> sessions) {}

  public record GeneratedPlan(StudyPlan plan, List<String> skippedTopicIds) {}
}
