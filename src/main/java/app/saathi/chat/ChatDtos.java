package app.saathi.chat;

import com.fasterxml.jackson.annotation.JsonInclude;
import jakarta.validation.constraints.*;
import java.time.Instant;
import java.util.List;

public final class ChatDtos {
  private ChatDtos() {}

  public record StartSession(
      @NotBlank @Size(max = 1000) String subject,
      @NotBlank @Size(max = 4000) String topic,
      String documentId) {}

  public record TutorAnswer(@NotBlank @Size(max = 4000) String answer) {}

  public record SendMessage(@NotBlank @Size(max = 10000) String message) {}

  public record TutorStart(
      String sessionId,
      String aiMessage,
      int questionCount,
      int questionLimit,
      String sessionStatus) {}

  public record TutorReply(
      String aiMessage,
      int questionCount,
      int questionLimit,
      String sessionStatus,
      List<String> weakAreas,
      boolean graded) {}

  public record TutorMessage(String role, String content) {}

  public record TutorSession(
      String id,
      String userId,
      String subject,
      String topic,
      String status,
      String currentConcept,
      List<String> weakAreas,
      int questionCount,
      int questionLimit,
      List<TutorMessage> conversationHistory,
      Instant createdAt,
      Instant updatedAt) {}

  public record AssistantReply(String sessionId, String reply, List<String> toolsUsed) {}

  public record AssistantMessage(
      String role,
      String content,
      Instant createdAt,
      @JsonInclude(JsonInclude.Include.NON_NULL) List<String> toolsUsed) {}

  public record AssistantSession(
      String id,
      String userId,
      String examId,
      List<AssistantMessage> messages,
      Instant createdAt,
      Instant updatedAt) {}
}
