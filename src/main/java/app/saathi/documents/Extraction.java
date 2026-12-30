package app.saathi.documents;

import static app.saathi.core.Api.*;
import static app.saathi.core.Row.row;

import app.saathi.ai.Gemini;
import app.saathi.core.*;
import com.fasterxml.jackson.databind.*;
import java.util.*;
import org.slf4j.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

@Service
class Extraction {
  private static final Logger log = LoggerFactory.getLogger(Extraction.class);
  private final Database db;
  private final Gemini ai;
  private final TransactionTemplate tx;

  Extraction(Database db, Gemini ai, TransactionTemplate tx) {
    this.db = db;
    this.ai = ai;
    this.tx = tx;
  }

  static String truncate(String text, int length) {
    return text.substring(0, Math.min(length, text.length()));
  }

  JsonNode syllabus(String text) {
    check(
        text != null && !text.isBlank(), "Provide syllabus text or upload a file to extract from");
    var result =
        ai.json(
            """
            Extract a syllabus outline. Preserve names and include only explicit content.
            If flat, group under one subject. Use empty arrays for absent children.
            JSON shape {subjects:[{name,topics:[{name,subtopics:[{name}]}]}]}.
            """
                + truncate(text, 20000),
            0);
    validate(result.path("subjects"), 0);
    return result;
  }

  private static void validate(JsonNode nodes, int depth) {
    if (!nodes.isArray()) throw Gemini.invalid();
    for (var node : nodes) {
      if (!node.path("name").isTextual() || node.get("name").asText().isBlank())
        throw Gemini.invalid();
      if (depth < 2) validate(node.path(depth == 0 ? "topics" : "subtopics"), depth + 1);
    }
  }

  void process(Row doc, String text) {
    String type = doc.str("category"), summary = null;
    double confidence = 0;
    try {
      var result =
          ai.json(
              "Classify the study resource. JSON {resourceType: SYLLABUS|NOTES|PYQ|GENERAL,confidence:0..1,summary:string up to 300 characters}. PYQ means past exam or practice questions.\n"
                  + truncate(text, 6000),
              0);
      String proposed = result.path("resourceType").asText("");
      double score = result.path("confidence").asDouble(-1);
      if (DocumentService.CATEGORIES.contains(proposed) && score >= 0 && score <= 1) {
        type = proposed;
        confidence = score;
        summary = truncate(result.path("summary").asText(""), 300);
      }
    } catch (Failure ex) {
      log.warn("Classification unavailable for {}", doc.id());
    }
    Row fields =
        row(
            "documentId",
            doc.id(),
            "resourceType",
            type,
            "summary",
            summary,
            "confidence",
            confidence,
            "topics",
            null,
            "questions",
            null);
    try {
      switch (type) {
        case "SYLLABUS" -> fields.put("topics", syllabus(text));
        case "NOTES" ->
            fields.put(
                "topics",
                array(
                    "Extract distinct concepts actually covered. JSON {topics:[{name,description}]}\n"
                        + text,
                    "topics"));
        case "PYQ" ->
            fields.put(
                "questions",
                array(
                    "Extract distinct past paper questions. JSON {questions:[{question,options?:string[],correctAnswer?:string,year?:string}]}. Include answers, years and options only when explicit.\n"
                        + text,
                    "questions"));
      }
    } catch (Failure ex) {
      if (type.equals("NOTES")) fields.put("topics", List.of());
      if (type.equals("PYQ")) fields.put("questions", List.of());
      log.warn("Structured extraction unavailable for {}", doc.id());
    }
    tx.executeWithoutResult(
        status -> {
          db.update(
              "Document",
              doc.id(),
              row(
                  "aiCategory",
                  fields.get("resourceType"),
                  "classificationConfidence",
                  fields.get("confidence")));
          var old =
              db.find("SELECT id FROM \"ResourceExtraction\" WHERE \"documentId\"=?", doc.id());
          if (old == null) db.insert("ResourceExtraction", fields);
          else db.update("ResourceExtraction", old.id(), fields);
        });
  }

  private JsonNode array(String prompt, String field) {
    var values = ai.json(prompt, 0).path(field);
    if (!values.isArray()) throw Gemini.invalid();
    return values;
  }
}
