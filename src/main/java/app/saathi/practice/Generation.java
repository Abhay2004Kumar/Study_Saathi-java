package app.saathi.practice;

import static app.saathi.core.Api.*;
import static app.saathi.core.Row.row;

import app.saathi.ai.*;
import app.saathi.core.*;
import app.saathi.practice.PracticeDtos.*;
import com.fasterxml.jackson.databind.JsonNode;
import java.util.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

@Service
class Generation {
  record Request(
      String subtopicId, Integer numberOfQuestions, Integer numberOfCards, String difficulty) {}

  private final GenerationRepository repository;
  private final ProjectionMapper mapper;
  private final Ownership access;
  private final Materials materials;
  private final StudyModel ai;
  private final TransactionTemplate tx;

  Generation(
      GenerationRepository repository,
      ProjectionMapper mapper,
      Ownership access,
      Materials materials,
      StudyModel ai,
      TransactionTemplate tx) {
    this.repository = repository;
    this.mapper = mapper;
    this.access = access;
    this.materials = materials;
    this.ai = ai;
    this.tx = tx;
  }

  private static int count(Integer n, int fallback, int max) {
    return n == null || n == 0 ? fallback : Math.max(1, Math.min(n, max));
  }

  Quiz quiz(String user, String exam, String topic, Request request) {
    return generate(
        user,
        exam,
        topic,
        request,
        false,
        (scope, result, error) ->
            mapper.one(saveQuiz(scope, result.path("questions"), error), Quiz.class));
  }

  List<Flashcard> cards(String user, String exam, String topic, Request request) {
    return generate(
        user,
        exam,
        topic,
        request,
        true,
        (scope, result, error) ->
            mapper.list(saveCards(scope, result.path("flashcards")), Flashcard.class));
  }

  @FunctionalInterface
  private interface SaveGenerated<T> {
    T save(Row scope, JsonNode result, String error);
  }

  private <T> T generate(
      String user, String exam, String topic, Request input, boolean cards, SaveGenerated<T> save) {
    var request = input == null ? new Request(null, null, null, null) : input;
    String difficulty = Objects.requireNonNullElse(request.difficulty(), "medium");
    check(
        Set.of("easy", "medium", "hard").contains(difficulty),
        "difficulty must be one of: easy, medium, hard");
    Row owned = access.topic(user, exam, topic);
    String sub = request.subtopicId();
    String child = sub == null ? null : repository.subtopic(sub, topic);
    String title = owned.name() + (child == null ? "" : " — " + child);
    var mapped = repository.mappedDocuments(user, topic, sub);
    var docs =
        materials.search(
            user,
            exam,
            null,
            mapped,
            owned.name()
                + (child == null ? "" : " " + child)
                + (cards ? " key concepts and terms" : ""),
            12);
    String error =
        "Not enough mapped material for this topic to generate "
            + (cards ? "flashcards" : "a quiz")
            + " yet — upload or map some notes first";
    check(!docs.isEmpty(), error);
    Row scope =
        row(
            "userId",
            user,
            "subjectId",
            owned.str("subjectId"),
            "topicId",
            topic,
            "subtopicId",
            sub,
            "sourceDocumentIds",
            docs.stream().map(d -> d.str("documentId")).distinct().toList());
    String instruction =
        cards
            ? "Generate "
                + count(request.numberOfCards(), 10, 20)
                + " distinct concise flashcards. JSON {flashcards:[{front,back,hint?}]}. Hints must not give away the answer."
            : "Generate "
                + count(request.numberOfQuestions(), 5, 15)
                + " diverse "
                + difficulty
                + " multiple-choice questions. JSON {questions:[{question,options:string[],correctAnswer,explanation}]}. Exactly four options. correctAnswer must match one option verbatim. Seed "
                + UUID.randomUUID();
    var result =
        ai.json(
            instruction
                + " Use only these sources for topic "
                + title
                + ".\n"
                + Materials.format(docs),
            cards ? .3 : .8);
    return tx.execute(
        status -> {
          repository.lockTopic(topic);
          if (!cards) scope.with("title", title).with("difficulty", difficulty);
          return save.save(scope, result, error);
        });
  }

  private List<Row> saveCards(Row scope, JsonNode cards) {
    if (!cards.isArray()) throw StudyModel.invalid();
    var seen = repository.existingFronts(scope.str("userId"), scope.str("topicId"));
    var saved = new ArrayList<Row>();
    for (var c : cards) {
      String front = c.path("front").asText(""), back = c.path("back").asText("");
      String key = Row.normalize(front);
      if (key.isEmpty() || back.isBlank() || !seen.add(key)) continue;
      var values =
          row(
              "front",
              front,
              "back",
              back,
              "hint",
              c.path("hint").textValue(),
              "normalizedFront",
              key);
      values.putAll(scope);
      saved.add(repository.addCard(values));
      if (saved.size() == 20) break;
    }
    return saved;
  }

  private Row saveQuiz(Row scope, JsonNode questions, String error) {
    var quiz = repository.addQuiz(scope);
    List<Row> saved = new ArrayList<>();
    for (var q : questions) {
      var options = q.path("options");
      String answer = q.path("correctAnswer").textValue();
      if (q.path("question").asText("").isBlank()
          || !options.isArray()
          || options.size() != 4
          || answer == null) continue;
      List<String> choices = new ArrayList<>();
      options.forEach(o -> choices.add(o.textValue()));
      if (choices.contains(null) || !choices.contains(answer)) continue;
      Row question =
          repository.addQuestion(
              row(
                  "quizId",
                  quiz.id(),
                  "question",
                  q.path("question").asText(),
                  "options",
                  choices,
                  "correctAnswer",
                  answer,
                  "explanation",
                  q.path("explanation").textValue(),
                  "difficulty",
                  quiz.str("difficulty")));
      saved.add(question.only("id", "question", "options", "difficulty"));
      if (saved.size() == 15) break;
    }
    check(!saved.isEmpty(), error);
    return quiz.only(
            "id", "title", "difficulty", "topicId", "subtopicId", "sourceDocumentIds", "createdAt")
        .with("questions", saved);
  }
}
