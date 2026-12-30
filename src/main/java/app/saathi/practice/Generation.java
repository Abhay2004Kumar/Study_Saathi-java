package app.saathi.practice;

import static app.saathi.core.Api.*;
import static app.saathi.core.Row.row;

import app.saathi.ai.*;
import app.saathi.core.*;
import com.fasterxml.jackson.databind.JsonNode;
import java.util.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

@Service
class Generation {
  record Request(
      String subtopicId, Integer numberOfQuestions, Integer numberOfCards, String difficulty) {}

  private final Database db;
  private final Ownership access;
  private final Materials materials;
  private final Gemini ai;
  private final TransactionTemplate tx;

  Generation(
      Database db, Ownership access, Materials materials, Gemini ai, TransactionTemplate tx) {
    this.db = db;
    this.access = access;
    this.materials = materials;
    this.ai = ai;
    this.tx = tx;
  }

  private static int count(Integer n, int fallback, int max) {
    return n == null || n == 0 ? fallback : Math.max(1, Math.min(n, max));
  }

  Object generate(String user, String exam, String topic, Request input, boolean cards) {
    var request = input == null ? new Request(null, null, null, null) : input;
    String difficulty = Objects.requireNonNullElse(request.difficulty(), "medium");
    check(
        Set.of("easy", "medium", "hard").contains(difficulty),
        "difficulty must be one of: easy, medium, hard");
    Row owned = access.topic(user, exam, topic);
    String sub = request.subtopicId();
    String child =
        sub == null
            ? null
            : db.require(
                    "Subtopic not found under this topic",
                    "SELECT name FROM \"Subtopic\" WHERE id=? AND \"topicId\"=?",
                    sub,
                    topic)
                .name();
    String title = owned.name() + (child == null ? "" : " — " + child);
    var mapped =
        db
            .list(
                """
                SELECT DISTINCT m."documentId" FROM "ResourceTopicMapping" m JOIN "Document" d ON d.id=m."documentId"
                WHERE m."topicId"=? AND (?::text IS NULL OR m."subtopicId"=?) AND m.status!='REJECTED' AND d."userId"=?
                """,
                topic,
                sub,
                sub,
                user)
            .stream()
            .map(m -> m.str("documentId"))
            .toList();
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
          db.require(
              "Topic not found in this exam",
              "SELECT id FROM \"Topic\" WHERE id=? FOR UPDATE",
              topic);
          if (cards) return saveCards(scope, result.path("flashcards"));
          return saveQuiz(
              scope.with("title", title).with("difficulty", difficulty),
              result.path("questions"),
              error);
        });
  }

  private List<Row> saveCards(Row scope, JsonNode cards) {
    if (!cards.isArray()) throw Gemini.invalid();
    var seen = new HashSet<String>();
    db.list(
            "SELECT \"normalizedFront\" FROM \"Flashcard\" WHERE \"userId\"=? AND \"topicId\"=?",
            scope.str("userId"),
            scope.str("topicId"))
        .forEach(c -> seen.add(c.str("normalizedFront")));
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
      saved.add(db.insert("Flashcard", values));
      if (saved.size() == 20) break;
    }
    return saved;
  }

  private Row saveQuiz(Row scope, JsonNode questions, String error) {
    var quiz = db.insert("Quiz", scope);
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
          db.insert(
              "QuizQuestion",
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
