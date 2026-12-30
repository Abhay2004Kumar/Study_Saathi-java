package app.saathi;

import static app.saathi.core.Row.row;

import com.fasterxml.jackson.databind.*;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.*;
import java.util.*;

/** Local Gemini protocol fixture. The production HTTP client still performs all serialization. */
final class ModelServer {
  private final HttpServer server;
  private final ObjectMapper mapper = new ObjectMapper();

  ModelServer() throws IOException {
    server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
    server.createContext(
        "/models/",
        exchange -> {
          try (exchange) {
            var request = mapper.readTree(exchange.getRequestBody());
            var embedding = row("values", Collections.nCopies(3072, .125));
            String path = exchange.getRequestURI().getPath();
            Object response;
            if (path.endsWith(":embedContent")) response = row("embedding", embedding);
            else if (path.endsWith(":batchEmbedContents"))
              response =
                  row(
                      "embeddings",
                      Collections.nCopies(request.path("requests").size(), embedding));
            else
              response =
                  row(
                      "candidates",
                      List.of(row("content", row("role", "model", "parts", parts(request)))));
            var bytes = mapper.writeValueAsBytes(response);
            exchange.getResponseHeaders().set("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, bytes.length);
            exchange.getResponseBody().write(bytes);
          }
        });
    server.start();
  }

  String url() {
    return "http://127.0.0.1:" + server.getAddress().getPort();
  }

  void stop() {
    server.stop(0);
  }

  private List<?> parts(JsonNode request) throws IOException {
    if (request.has("tools")) {
      if (request.path("contents").toString().contains("functionResponse"))
        return List.of(row("text", "Your exam overview is ready."));
      return List.of(
          row("functionCall", row("name", "get_mastery_overview", "args", row())),
          row(
              "functionCall",
              row("name", "get_topic_pyq_importance", "args", row("topicName", "Sets"))),
          row("functionCall", row("name", "get_due_flashcard_count", "args", row())),
          row("functionCall", row("name", "get_todays_study_plan", "args", row())),
          row(
              "functionCall",
              row("name", "search_study_material", "args", row("question", "What is a set?"))));
    }
    String prompt = request.at("/contents/0/parts/0/text").asText();
    return List.of(row("text", mapper.writeValueAsString(output(prompt))));
  }

  private Object output(String prompt) throws IOException {
    if (prompt.contains("Start a study session")) {
      if (prompt.contains("Database systems"))
        return row(
            "concept",
            "Normalization",
            "explanation",
            "Consider the determinant in each dependency.",
            "question",
            "Which normal form requires every determinant of a nontrivial dependency to be a superkey?",
            "answer",
            "BCNF",
            "reason",
            "3NF also allows a prime attribute on the right. BCNF requires a superkey.");
      return setsLesson();
    }
    if (prompt.contains("Transcript: ")) {
      var input =
          mapper.readTree(
              prompt.substring(prompt.indexOf("Transcript: ") + 12, prompt.indexOf("\nSources:")));
      var message = input.path("studentMessage").asText();
      var questions = input.path("questions");
      var active = questions.get(questions.size() - 1).path("question").asText();
      if (message.equals("3NF") && active.contains("superkey"))
        return row(
            "kind",
            "incorrect",
            "weakArea",
            "Normalization",
            "feedback",
            "You chose a less restrictive form. 3NF permits a prime attribute on the right even when the determinant is not a superkey.",
            "next",
            row(
                "concept",
                "Normalization",
                "explanation",
                "Test the determinant first.",
                "question",
                "Can a non-key determinant ever satisfy BCNF?",
                "answer",
                "No",
                "reason",
                "The determinant must be a superkey for any nontrivial dependency."));
      if (message.equals("No") && active.contains("non-key"))
        return row(
            "kind",
            "correct",
            "feedback",
            "Correct. You identified the restriction.",
            "next",
            row(
                "concept",
                "Storage",
                "explanation",
                "An in-memory buffer can absorb writes.",
                "question",
                "Which index uses a MemTable?",
                "answer",
                "LSM tree",
                "reason",
                "An LSM tree buffers writes before flushing them."));
      if (message.equals("Can I get a hint?") && active.contains("MemTable"))
        return row("kind", "help", "feedback", "Think of an index that merges sorted runs.");
      if (message.equals("Is it an LSM tree?") && active.contains("MemTable"))
        return row(
            "kind", "correct", "feedback", "Correct. It merges sorted runs.", "next", setsLesson());
      if (message.equals("What was the answer for first question?")
          && questions.get(0).path("question").asText().contains("superkey"))
        return row("kind", "help", "feedback", "The answer was BCNF.");
      return row(
          "kind",
          "incorrect",
          "weakArea",
          "Sets",
          "feedback",
          "Recall the definition.",
          "next",
          setsLesson());
    }
    if (prompt.contains("hasReadableText"))
      return row("hasReadableText", true, "extractedText", "Mathematics: Sets");
    if (prompt.contains("syllabus outline"))
      return row(
          "subjects",
          List.of(
              row("name", "Math", "topics", List.of(row("name", "Sets", "subtopics", List.of())))));
    if (prompt.contains("Classify"))
      return row("resourceType", "PYQ", "summary", "Past exam", "confidence", .98);
    if (prompt.contains("Extract distinct past"))
      return row(
          "questions",
          List.of(
              row("question", "What is a set?", "year", "Exam 2023"),
              row("question", "what IS  a set?")));
    if (prompt.contains("mappings:"))
      return row(
          "mappings",
          List.of(
              row("topicName", "Sets", "questionLabel", "Q1", "confidence", .55),
              row("topicName", "Invented", "confidence", 1)));
    if (prompt.contains("multiple-choice questions"))
      return row(
          "questions",
          List.of(
              row(
                  "question",
                  "How many?",
                  "options",
                  List.of("1", "2", "3", "4"),
                  "correctAnswer",
                  "2",
                  "explanation",
                  "Two elements."),
              row("question", "Bad item", "options", List.of("1"), "correctAnswer", "2")));
    if (prompt.contains("flashcards:"))
      return row(
          "flashcards",
          List.of(
              row("front", "What is a set?", "back", "A collection."),
              row("front", "what IS a set?", "back", "Duplicate")));
    if (prompt.contains("foundInMaterials"))
      return row(
          "answer",
          "A collection.",
          "foundInMaterials",
          true,
          "usedSourceIds",
          List.of("S1", "S99"));
    return row();
  }

  private Object setsLesson() {
    return row(
        "concept",
        "Sets",
        "explanation",
        "Consider a collection.",
        "question",
        "What is a set?",
        "answer",
        "A collection of distinct objects",
        "reason",
        "Identical elements count once.");
  }
}
