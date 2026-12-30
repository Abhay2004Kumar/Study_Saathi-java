package app.saathi.exam;

import static app.saathi.core.Api.*;
import static app.saathi.core.Row.row;

import app.saathi.core.*;
import app.saathi.exam.ExamDtos.*;
import app.saathi.exam.ExamRepository.Level;
import java.time.*;
import java.time.format.*;
import java.util.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional
class ExamService {
  private final ExamRepository exams;
  private final ProjectionMapper mapper;

  ExamService(ExamRepository exams, ProjectionMapper mapper) {
    this.exams = exams;
    this.mapper = mapper;
  }

  @Transactional(readOnly = true)
  public List<ExamSummary> list(String user) {
    return mapper.list(exams.list(user), ExamSummary.class);
  }

  @Transactional(readOnly = true)
  public ExamDetails get(String user, String id) {
    return mapper.one(exams.get(user, id), ExamDetails.class);
  }

  public ExamDetails create(String user, ExamCreate body) {
    String id =
        exams.create(
            row(
                "userId",
                user,
                "name",
                body.name().trim(),
                "description",
                body.description(),
                "examDate",
                body.examDate() == null ? null : date(body.examDate()),
                "availableHoursPerDay",
                body.availableHoursPerDay(),
                "metadata",
                body.metadata()));
    if (body.subjects() != null) sync(user, id, 0, body.subjects());
    return get(user, id);
  }

  public ExamDetails update(String user, String id, ExamPatch body) {
    exams.lock(user, id);
    Row changes = row();
    changes.putAll(body.changes());
    check(!changes.isEmpty(), "Exam fields are required");
    changes.computeIfPresent("examDate", (key, value) -> date((String) value));
    exams.update(id, changes);
    return get(user, id);
  }

  public ExamDetails replace(String user, String id, List<SubjectInput> subjects) {
    exams.lock(user, id);
    sync(user, id, 0, subjects);
    return get(user, id);
  }

  public void delete(String user, String id) {
    exams.lock(user, id);
    exams.delete(id);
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

  // Match only within this parent. Temporary names let siblings swap names in one transaction.
  private void sync(String user, String parent, int depth, List<? extends SyllabusNode> nodes) {
    Level level = Level.values()[depth];
    var previous = exams.siblings(level, parent);
    Map<String, Row> byId = new HashMap<>(), byName = new HashMap<>();
    for (Row old : previous) {
      byId.put(old.id(), old);
      byName.put(old.name().toLowerCase(Locale.ROOT), old);
    }

    if (!previous.isEmpty()) exams.reserveNames(level, parent);
    Set<String> names = new HashSet<>();
    int index = 0;
    for (var node : nodes) {
      String name = node.name().trim(), key = name.toLowerCase(Locale.ROOT);
      check(
          names.add(key),
          "Duplicate " + level.name().toLowerCase(Locale.ROOT) + " name \"" + name + "\"");
      Row existing = byId.getOrDefault(node.id(), byName.get(key));
      if (existing != null) {
        byId.remove(existing.id());
        byName.remove(existing.name().toLowerCase(Locale.ROOT));
      }
      Row saved =
          exams.save(
              level,
              user,
              parent,
              existing,
              row("name", name, "description", node.description(), "orderIndex", index++));
      if (level != Level.SUBTOPIC && (existing != null || !node.children().isEmpty()))
        sync(user, saved.id(), depth + 1, node.children());
    }
    for (String removed : byId.keySet()) exams.remove(level, removed);
  }
}
