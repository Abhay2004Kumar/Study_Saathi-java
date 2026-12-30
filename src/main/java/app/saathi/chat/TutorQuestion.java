package app.saathi.chat;

import static app.saathi.core.Api.*;

import app.saathi.ai.StudyModel;
import app.saathi.core.*;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import java.util.*;
import java.util.regex.*;

/** The answer key stays inside the persisted conversation and is omitted from session responses. */
record TutorQuestion(String concept, String question, String answer, String reason) {
  static TutorQuestion generated(JsonNode node) {
    return new TutorQuestion(
        required(node, "concept"),
        required(node, "question"),
        required(node, "answer"),
        required(node, "reason"));
  }

  static String required(JsonNode node, String key) {
    var value = node.path(key);
    if (!value.isTextual() || value.asText().isBlank()) throw StudyModel.invalid();
    return value.asText().strip();
  }

  static List<TutorQuestion> history(ArrayNode messages) {
    List<TutorQuestion> questions = new ArrayList<>();
    for (var message : messages) {
      if (!"ai".equals(message.path("role").asText())) continue;
      if (message.has("lesson")) questions.add(generated(message.path("lesson")));
      else if (!message.has("kind")) {
        // Older Spring and Express sessions only recorded the visible text.
        String text = message.path("content").asText();
        int marker = text.lastIndexOf("❓");
        if (marker >= 0)
          questions.add(
              new TutorQuestion("", text.substring(marker + "❓".length()).strip(), "", ""));
      }
    }
    return questions;
  }

  private static final List<String> ORDINALS =
      List.of("first", "second", "third", "fourth", "fifth", "sixth");
  private static final Pattern NUMBER =
      Pattern.compile(
          "\\b(?:q(?:uestion)?\\s*(?:number\\s*)?#?\\s*(\\d{1,3})|(\\d{1,3})(?:st|nd|rd|th)\\s+question)\\b");
  private static final Pattern NAMED =
      Pattern.compile(
          "\\b(?:i mean|i meant|answer (?:for|to)|what about|remind me (?:of|about))\\s+(?:the )?(.{2,60}?)\\s+question\\b");
  private static final Pattern RECALL =
      Pattern.compile(
          "\\b(?:what(?:'s| was| is|s)? (?:the )?(?:correct )?answer|answer (?:for|to)|i mean|i meant|remind me|what about|show (?:me )?(?:the )?answer)\\b");

  // Resolve direct lookups locally. Open-ended requests (why, hints, comparisons) use the tutor.
  static OptionalInt reference(String text, List<TutorQuestion> questions) {
    var input = Row.normalize(text).replace('’', '\'');
    if (!RECALL.matcher(input).find() || input.matches(".*\\b(why|hint|compare|explain|how)\\b.*"))
      return OptionalInt.empty();
    var number = NUMBER.matcher(input);
    if (number.find())
      return OptionalInt.of(
          Integer.parseInt(number.group(1) != null ? number.group(1) : number.group(2)));
    for (int i = 0; i < ORDINALS.size(); i++) {
      if (input.matches(".*\\b" + ORDINALS.get(i) + " (?:question|one)\\b.*"))
        return OptionalInt.of(i + 1);
    }
    var named = NAMED.matcher(input);
    if (named.find()) {
      String phrase = named.group(1);
      int found = 0;
      for (int i = 0; i < questions.size(); i++) {
        var q = questions.get(i);
        if (Row.normalize(q.question() + " " + q.concept()).contains(phrase)) {
          if (found != 0) return OptionalInt.empty();
          found = i + 1;
        }
      }
      if (found != 0) return OptionalInt.of(found);
    }
    return OptionalInt.empty();
  }
}
