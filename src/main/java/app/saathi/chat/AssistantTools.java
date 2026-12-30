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
  private final ProgressService progress;
  private final PlanService plans;
  private final Materials materials;
  private final Flashcards cards;

  AssistantTools(
      ProgressService progress, PlanService plans, Materials materials, Flashcards cards) {
    this.progress = progress;
    this.plans = plans;
    this.materials = materials;
    this.cards = cards;
  }

  List<StudyModel.Tool> definitions() {
    return List.of(
        new StudyModel.Tool(
            "search_study_material",
            "Answer a course question using uploaded material.",
            "question"),
        new StudyModel.Tool(
            "get_mastery_overview",
            "Quiz accuracy, strengths, weaknesses and readiness by topic.",
            null),
        new StudyModel.Tool(
            "get_topic_pyq_importance",
            "Past exam frequency for a named syllabus topic.",
            "topicName"),
        new StudyModel.Tool("get_todays_study_plan", "Today's scheduled study sessions.", null),
        new StudyModel.Tool(
            "get_due_flashcard_count", "Number of flashcards due for review.", null));
  }

  Object execute(String user, String exam, String name, JsonNode args) {
    return switch (name) {
      case "search_study_material" -> {
        String question = args.path("question").asText("");
        if (question.isBlank()) yield "A question is required";
        var result = materials.ask(user, question, exam, null);
        yield result.foundInMaterials()
            ? row("answer", result.answer(), "sources", result.sources())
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
        var topic = progress.topic(user, exam, args.path("topicName").asText());
        yield topic == null
            ? "Topic not found"
            : row("topic", topic.name(), "frequency", progress.importance(user, exam, topic.id()));
      }
      case "get_todays_study_plan" ->
          !plans.exists(user, exam)
              ? "No study plan has been generated for this exam yet."
              : plans.today(user, exam);
      case "get_due_flashcard_count" -> cards.due(user, exam, 200).size();
      default -> throw StudyModel.invalid();
    };
  }
}
