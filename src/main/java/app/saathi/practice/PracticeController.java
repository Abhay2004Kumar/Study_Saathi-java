package app.saathi.practice;

import static app.saathi.core.Api.*;

import app.saathi.auth.CurrentUser;
import app.saathi.core.*;
import app.saathi.practice.PracticeDtos.*;
import jakarta.validation.Valid;
import java.util.*;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api")
class PracticeController {
  private final Ownership access;
  private final Generation generation;
  private final QuizService quizzes;
  private final Flashcards cards;

  PracticeController(
      Ownership access, Generation generation, QuizService quizzes, Flashcards cards) {

    this.access = access;
    this.generation = generation;
    this.quizzes = quizzes;
    this.cards = cards;
  }

  @PostMapping("/exams/{id}/topics/{topic}/quizzes")
  @ResponseStatus(HttpStatus.CREATED)
  Response<Quiz> generateQuiz(
      @CurrentUser String user,
      @PathVariable String id,
      @PathVariable String topic,
      @RequestBody(required = false) Generation.Request body) {
    return ok(generation.quiz(user, id, topic, body));
  }

  @GetMapping("/exams/{id}/topics/{topic}/quizzes")
  Response<List<QuizSummary>> quizzes(
      @CurrentUser String user, @PathVariable String id, @PathVariable String topic) {
    access.topic(user, id, topic);
    return ok(quizzes.list(user, topic));
  }

  @GetMapping("/quizzes/{id}")
  Response<Quiz> quiz(@CurrentUser String user, @PathVariable String id) {
    return ok(quizzes.quiz(user, id));
  }

  @PostMapping("/quizzes/{id}/submit")
  @ResponseStatus(HttpStatus.CREATED)
  Response<Attempt> submit(
      @CurrentUser String user, @PathVariable String id, @Valid @RequestBody Submission body) {
    return ok(quizzes.submit(user, id, body.answers()));
  }

  @GetMapping("/quizzes/{id}/attempts")
  Response<List<AttemptSummary>> attempts(@CurrentUser String user, @PathVariable String id) {
    return ok(quizzes.attempts(user, id));
  }

  @GetMapping("/quizzes/{id}/attempts/{attempt}")
  Response<Attempt> attempt(
      @CurrentUser String user, @PathVariable String id, @PathVariable String attempt) {
    return ok(quizzes.attempt(user, id, attempt));
  }

  @PostMapping("/exams/{id}/topics/{topic}/flashcards")
  @ResponseStatus(HttpStatus.CREATED)
  Response<List<Flashcard>> generateCards(
      @CurrentUser String user,
      @PathVariable String id,
      @PathVariable String topic,
      @RequestBody(required = false) Generation.Request body) {
    return ok(generation.cards(user, id, topic, body));
  }

  @GetMapping("/exams/{id}/topics/{topic}/flashcards")
  Response<List<Flashcard>> cards(
      @CurrentUser String user, @PathVariable String id, @PathVariable String topic) {
    access.topic(user, id, topic);
    return ok(cards.list(user, topic));
  }

  @GetMapping("/exams/{id}/flashcards/due")
  Response<List<Flashcard>> due(
      @CurrentUser String user,
      @PathVariable String id,
      @RequestParam(defaultValue = "50") String limit) {
    access.exam(user, id);
    int count;
    try {
      count = Integer.parseInt(limit);
    } catch (NumberFormatException ex) {
      count = 50;
    }
    return ok(cards.due(user, id, count));
  }

  @PostMapping("/flashcards/{id}/review")
  Response<Flashcard> review(
      @CurrentUser String user, @PathVariable String id, @Valid @RequestBody Review body) {
    return ok(cards.review(user, id, body.grade()));
  }
}
