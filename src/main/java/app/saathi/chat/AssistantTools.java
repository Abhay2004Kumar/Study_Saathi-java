package app.saathi.chat;

import static app.saathi.core.Api.*;
import static app.saathi.core.Row.row;

import app.saathi.ai.*;
import app.saathi.core.*;
import app.saathi.practice.Flashcards;
import app.saathi.study.*;
import com.fasterxml.jackson.databind.JsonNode;
import java.util.*;
import org.springframework.stereotype.Component;

@Component
class AssistantTools {
  private final Database db;
  private final ProgressService progress;
  private final PlanService plans;
  private final Materials materials;
  private final Flashcards cards;

  AssistantTools(
      Database db,
      ProgressService progress,
      PlanService plans,
      Materials materials,
      Flashcards cards) {
    this.db = db;
    this.progress = progress;
    this.plans = plans;
    this.materials = materials;
    this.cards = cards;
  }

  private static Row tool(String name, String description, String parameter) {
    Row declaration = row("name", name, "description", description);
    if (parameter != null)
      declaration.put(
          "parameters",
          row(
              "type",
              "OBJECT",
              "properties",
              row(parameter, row("type", "STRING")),
              "required",
              List.of(parameter)));
    return declaration;
  }

  List<Row> definitions() {
    return List.of(
        tool(
            "search_study_material",
            "Answer a course question using uploaded material.",
            "question"),
        tool(
            "get_mastery_overview",
            "Quiz accuracy, strengths, weaknesses and readiness by topic.",
            null),
        tool(
            "get_topic_pyq_importance",
            "Past exam frequency for a named syllabus topic.",
            "topicName"),
        tool("get_todays_study_plan", "Today's scheduled study sessions.", null),
        tool("get_due_flashcard_count", "Number of flashcards due for review.", null));
  }

  Object execute(String user, String exam, String name, JsonNode args) {
    return switch (name) {
      case "search_study_material" -> {
        String question = args.path("question").asText("");
        if (question.isBlank()) yield "A question is required";
        Row result = materials.ask(user, question, exam, null);
        yield Boolean.TRUE.equals(result.get("foundInMaterials"))
            ? result.only("answer", "sources")
            : "Nothing relevant was found in the materials uploaded for this exam.";
      }
      case "get_mastery_overview" ->
          progress.overview(user, exam).stream()
              .map(
                  p ->
                      row(
                          "topic",
                          p.topic().name(),
                          "level",
                          p.mastery().level(),
                          "accuracy",
                          p.mastery().accuracy(),
                          "attempts",
                          p.mastery().attemptCount()))
              .toList();
      case "get_topic_pyq_importance" -> {
        Row topic =
            db.find(
                "SELECT t.id,t.name FROM \"Topic\" t JOIN \"Subject\" s ON s.id=t.\"subjectId\" WHERE s.\"userId\"=? AND s.\"examId\"=? AND lower(t.name)=lower(?) LIMIT 1",
                user,
                exam,
                args.path("topicName").asText());
        yield topic == null
            ? "Topic not found"
            : row("topic", topic.name(), "frequency", progress.importance(user, exam, topic.id()));
      }
      case "get_todays_study_plan" ->
          db.find("SELECT id FROM \"StudyPlan\" WHERE \"examId\"=? AND \"userId\"=?", exam, user)
                  == null
              ? "No study plan has been generated for this exam yet."
              : plans.today(user, exam);
      case "get_due_flashcard_count" -> cards.due(user, exam, 200).size();
      default -> throw Gemini.invalid();
    };
  }
}
