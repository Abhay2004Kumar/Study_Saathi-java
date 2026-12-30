package app.saathi.exam;

import static app.saathi.core.Api.*;
import static app.saathi.core.Row.row;
import static java.util.stream.Collectors.groupingBy;

import app.saathi.core.*;
import com.fasterxml.jackson.databind.JsonNode;
import java.time.*;
import java.time.format.*;
import java.util.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
class ExamService {
  private final Database db;
  private final Ownership access;

  ExamService(Database db, Ownership access) {
    this.db = db;
    this.access = access;
  }

  List<Row> list(String user) {
    return db.list(
        """
        SELECT e.*,json_build_object('subjects',(SELECT count(*) FROM "Subject" s WHERE s."examId"=e.id)) AS "_count"
        FROM "Exam" e WHERE e."userId"=? ORDER BY e."createdAt" DESC
        """,
        user);
  }

  @Transactional(readOnly = true)
  public Row get(String user, String exam) {
    Row root = access.exam(user, exam);
    var subjects =
        db.list("SELECT * FROM \"Subject\" WHERE \"examId\"=? ORDER BY \"orderIndex\"", exam);
    var topics =
        db.list(
            "SELECT t.* FROM \"Topic\" t JOIN \"Subject\" s ON s.id=t.\"subjectId\" WHERE s.\"examId\"=? ORDER BY t.\"orderIndex\"",
            exam);
    var children =
        db
            .list(
                """
                SELECT c.* FROM "Subtopic" c JOIN "Topic" t ON c."topicId"=t.id
                JOIN "Subject" s ON s.id=t."subjectId" WHERE s."examId"=? ORDER BY c."orderIndex"
                """,
                exam)
            .stream()
            .collect(groupingBy(c -> c.str("topicId")));
    topics.forEach(t -> t.put("subtopics", children.getOrDefault(t.id(), List.of())));
    var bySubject = topics.stream().collect(groupingBy(t -> t.str("subjectId")));
    subjects.forEach(s -> s.put("topics", bySubject.getOrDefault(s.id(), List.of())));
    return root.with("subjects", subjects);
  }

  @Transactional
  public Row create(String user, JsonNode body) {
    Row exam = db.insert("Exam", fields(body, true).with("userId", user));
    if (body.has("subjects")) sync(user, exam.id(), 0, body.get("subjects"));
    return get(user, exam.id());
  }

  @Transactional
  public Row update(String user, String id, JsonNode body) {
    lock(user, id);
    db.update("Exam", id, fields(body, false));
    return get(user, id);
  }

  @Transactional
  public Row replace(String user, String id, JsonNode subjects) {
    lock(user, id);
    sync(user, id, 0, subjects);
    return get(user, id);
  }

  @Transactional
  public void delete(String user, String id) {
    lock(user, id);
    db.execute("DELETE FROM \"Exam\" WHERE id=?", id);
  }

  private void lock(String user, String id) {
    db.require(
        "Exam not found",
        "SELECT id FROM \"Exam\" WHERE id=? AND \"userId\"=? FOR UPDATE",
        id,
        user);
  }

  private static String name(JsonNode node, int max) {
    String value = node.path("name").asText("").trim();
    check(
        node.path("name").isTextual() && !value.isBlank() && value.length() <= max, "Invalid name");
    return value;
  }

  private static String description(JsonNode node) {
    JsonNode value = node.path("description");
    check(
        value.isMissingNode()
            || value.isNull()
            || value.isTextual() && value.asText().length() <= 2000,
        "Invalid description");
    return value.textValue();
  }

  private static Instant date(String input) {
    try {
      if (input.length() == 10)
        return LocalDate.parse(input).atStartOfDay(ZoneOffset.UTC).toInstant();
      return Instant.from(
          new DateTimeFormatterBuilder()
              .append(DateTimeFormatter.ISO_DATE_TIME)
              .parseDefaulting(java.time.temporal.ChronoField.OFFSET_SECONDS, 0)
              .toFormatter()
              .parse(input));
    } catch (DateTimeException ex) {
      throw bad("Invalid examDate");
    }
  }

  private static Row fields(JsonNode body, boolean creating) {
    check(body.isObject() && !body.isEmpty(), "Exam fields are required");
    Row result = row();
    if (creating || body.has("name")) result.put("name", name(body, 200));
    body.properties()
        .forEach(
            field -> {
              JsonNode v = field.getValue();
              switch (field.getKey()) {
                case "name" -> {}
                case "subjects" -> check(creating && v.isArray(), "Invalid subjects");
                case "description" -> result.put("description", description(body));
                case "examDate" ->
                    result.put("examDate", v.isNull() && !creating ? null : date(v.asText()));
                case "availableHoursPerDay" -> {
                  check(
                      v.isNull() && !creating
                          || v.asDouble() > 0 && v.asDouble() <= 24 && !v.isBoolean(),
                      "Invalid availableHoursPerDay");
                  result.put("availableHoursPerDay", v.isNull() ? null : v.asDouble());
                }
                case "metadata" -> {
                  check(v.isObject(), "Invalid metadata");
                  result.put("metadata", v);
                }
                default -> throw bad("Unexpected exam field");
              }
            });
    return result;
  }

  private record Level(String table, String parent, String children) {}

  private static final List<Level> LEVELS =
      List.of(
          new Level("Subject", "examId", "topics"),
          new Level("Topic", "subjectId", "subtopics"),
          new Level("Subtopic", "topicId", null));

  // Match only inside the current parent. Temporary names allow two siblings to swap names.
  private void sync(String user, String parent, int depth, JsonNode nodes) {
    Level level = LEVELS.get(depth);
    check(nodes.isArray(), "Expected a syllabus array");
    String table = "\"" + level.table() + "\"";
    var previous =
        db.list("SELECT id,name FROM " + table + " WHERE \"" + level.parent() + "\"=?", parent);
    Map<String, Row> byId = new HashMap<>(), byName = new HashMap<>();
    for (Row old : previous) {
      byId.put(old.id(), old);
      byName.put(old.name().toLowerCase(Locale.ROOT), old);
    }
    if (!previous.isEmpty())
      db.execute(
          "UPDATE " + table + " SET name=?||id WHERE \"" + level.parent() + "\"=?",
          UUID.randomUUID().toString(),
          parent);
    Set<String> names = new HashSet<>();
    int index = 0;
    for (JsonNode node : nodes) {
      String name = name(node, 150), key = name.toLowerCase(Locale.ROOT);
      check(
          names.add(key),
          "Duplicate " + level.table().toLowerCase(Locale.ROOT) + " name \"" + name + "\"");
      node.fieldNames()
          .forEachRemaining(
              k ->
                  check(
                      Set.of("id", "name", "description").contains(k) || k.equals(level.children()),
                      "Invalid syllabus field"));
      String id = node.path("id").textValue();
      if (node.has("id"))
        check(
            id != null && id.matches("(?i)[a-f0-9]{8}(-[a-f0-9]{4}){3}-[a-f0-9]{12}"),
            "Invalid syllabus id");
      Row existing = byId.getOrDefault(id, byName.get(key));
      Row values = row("name", name, "description", description(node), "orderIndex", index++);
      Row saved;
      if (existing != null) {
        byId.remove(existing.id());
        byName.remove(existing.name().toLowerCase(Locale.ROOT));
        saved = db.update(level.table(), existing.id(), values);
      } else {
        values.put(level.parent(), parent);
        if (depth == 0) values.put("userId", user);
        saved = db.insert(level.table(), values);
      }
      if (level.children() != null) {
        JsonNode children =
            node.has(level.children())
                ? node.get(level.children())
                : com.fasterxml.jackson.databind.node.JsonNodeFactory.instance.arrayNode();
        if (existing != null || !children.isEmpty() || !children.isArray())
          sync(user, saved.id(), depth + 1, children);
      }
    }
    for (String removed : byId.keySet())
      db.execute("DELETE FROM " + table + " WHERE id=?", removed);
  }
}
