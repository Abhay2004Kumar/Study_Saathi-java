package app.saathi.documents;

import static app.saathi.core.Api.*;
import static app.saathi.core.Row.row;

import app.saathi.ai.StudyModel;
import app.saathi.core.*;
import com.fasterxml.jackson.databind.*;
import java.util.*;
import java.util.regex.Pattern;
import org.springframework.stereotype.Service;

@Service
class MappingService {
  private static final String NO_CONTENT =
      "This exam has no syllabus yet, or this document has no processed content — nothing to map";
  private static final String NO_QUESTIONS =
      "Nothing to analyze — this needs to be a PYQ resource with extracted questions and an exam that has a syllabus";
  private static final Pattern YEAR = Pattern.compile("(19|20)\\d{2}");
  private final MappingRepository repository;
  private final StudyModel ai;
  private final ObjectMapper json;

  MappingService(MappingRepository repository, StudyModel ai, ObjectMapper json) {
    this.repository = repository;
    this.ai = ai;
    this.json = json;
  }

  private record Target(String topic, String subtopic) {}

  void map(Row doc, boolean questions) {
    check(
        doc.get("examId") != null,
        questions
            ? "Link this document to an exam before analyzing its questions"
            : "Link this document to an exam before mapping it to topics");
    var catalog = repository.catalog(doc);
    check(!catalog.isEmpty(), questions ? NO_QUESTIONS : NO_CONTENT);
    Map<String, Target> targets = new HashMap<>();
    Set<String> names = new LinkedHashSet<>();
    for (Row t : catalog) {
      names.add(
          t.str("subject")
              + " > "
              + t.name()
              + (t.get("child") == null ? "" : " > " + t.str("child")));
      targets.put(Row.normalize(t.name()), new Target(t.id(), null));
      if (t.get("child") != null)
        targets.put(Row.normalize(t.str("child")), new Target(t.id(), t.str("subtopicId")));
    }
    var inputs = questions ? questions(doc) : new LinkedHashMap<String, Row>();
    String source;
    if (questions) {
      var block = new StringBuilder();
      inputs.forEach(
          (label, q) ->
              block.append(label).append(": ").append(q.str("questionText")).append("\n"));
      source = block.toString();
    } else source = content(doc.id());
    String task =
        questions
            ? "For each question choose the single most relevant topic or subtopic. Include its questionLabel such as Q1."
            : "Identify covered topics and subtopics. Include integer startPage and endPage only where labeled.";
    JsonNode mappings;
    try {
      mappings =
          ai.json(
                  task
                      + " Return JSON {mappings:[{topicName,confidence:0..1,"
                      + (questions ? "questionLabel" : "startPage?,endPage?")
                      + "}]}. Use exact syllabus names. Skip unclear matches. Syllabus (subject > topic > subtopic):\n"
                      + String.join("\n", names)
                      + "\nMaterial:\n"
                      + source,
                  0)
              .path("mappings");
      if (!mappings.isArray()) throw StudyModel.invalid();
    } catch (Failure ex) {
      if (!questions) throw ex;
      mappings = json.createArrayNode();
    }
    var rows = new ArrayList<Row>();
    for (var m : mappings) {
      Target target = targets.get(Row.normalize(m.path("topicName").asText("")));
      if (target == null) continue;
      double confidence = m.path("confidence").asDouble(0);
      if (confidence < 0 || confidence > 1) continue;
      Row r =
          questions
              ? inputs.get(m.path("questionLabel").asText(""))
              : row(
                  "documentId",
                  doc.id(),
                  "startPage",
                  page(m.get("startPage")),
                  "endPage",
                  page(m.get("endPage")));
      if (r == null) continue;
      r.with("topicId", target.topic())
          .with("subtopicId", target.subtopic())
          .with("confidence", confidence)
          .with("status", confidence >= .6 ? "CONFIRMED" : "PENDING_REVIEW");
      if (!questions) rows.add(r);
    }
    if (questions) rows.addAll(inputs.values());
    repository.replace(doc, questions, rows);
  }

  private static Integer page(JsonNode n) {
    return n != null && n.isIntegralNumber() && n.canConvertToInt() ? n.intValue() : null;
  }

  private String content(String id) {
    var chunks = repository.chunks(id);
    check(!chunks.isEmpty(), NO_CONTENT);
    var text = new StringBuilder();
    for (var c : chunks) {
      if (c.get("page") != null) text.append("[Page ").append(c.str("page")).append("] ");
      text.append(c.str("content")).append("\n\n");
      if (text.length() >= 20000) break;
    }
    return Extraction.truncate(text.toString(), 20000);
  }

  private Map<String, Row> questions(Row doc) {
    check(
        "PYQ".equals(doc.get("aiCategory") != null ? doc.get("aiCategory") : doc.get("category")),
        NO_QUESTIONS);
    Row extraction = repository.questionsForMapping(doc);
    check(extraction != null && extraction.get("questions") instanceof List, NO_QUESTIONS);
    JsonNode questions = json.valueToTree(extraction.get("questions"));
    Map<String, Row> rows = new LinkedHashMap<>();
    Set<String> seen = new HashSet<>();
    for (var q : questions) {
      String question = q.path("question").asText(""), key = Row.normalize(question);
      if (key.isBlank() || !seen.add(key)) continue;
      var year = YEAR.matcher(q.path("year").asText(""));
      rows.put(
          "Q" + (rows.size() + 1),
          row(
              "documentId",
              doc.id(),
              "questionText",
              question,
              "normalizedText",
              key,
              "year",
              year.find() ? Integer.valueOf(year.group()) : null,
              "options",
              q.path("options").isArray() ? q.get("options") : null,
              "correctAnswer",
              q.path("correctAnswer").textValue(),
              "status",
              "PENDING_REVIEW"));
      if (rows.size() == 60) break;
    }
    check(!rows.isEmpty(), NO_QUESTIONS);
    return rows;
  }
}
