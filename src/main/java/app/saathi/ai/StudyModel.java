package app.saathi.ai;

import app.saathi.core.Api.Failure;
import com.fasterxml.jackson.databind.JsonNode;
import java.util.List;

public interface StudyModel {
  record Tool(String name, String description, String parameter) {}

  record Message(boolean student, String text) {}

  @FunctionalInterface
  interface ToolExecutor {
    Object execute(String name, JsonNode arguments);
  }

  String converse(String system, List<Message> messages, List<Tool> tools, ToolExecutor executor);

  JsonNode json(String prompt, double temperature);

  String transcribe(String type, byte[] bytes);

  String embed(String query);

  List<String> embedBatch(List<String> documents);

  static Failure invalid() {
    return new Failure(502, "Invalid response from AI service");
  }
}
