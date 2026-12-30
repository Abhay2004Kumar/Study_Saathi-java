package app.saathi.practice;

import static app.saathi.core.Api.*;

import app.saathi.core.*;
import java.util.*;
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
  Row generateQuiz(
      @RequestAttribute String user,
      @PathVariable String id,
      @PathVariable String topic,
      @RequestBody(required = false) Generation.Request body) {
    return ok(generation.generate(user, id, topic, body, false));
  }

  @GetMapping("/exams/{id}/topics/{topic}/quizzes")
  Row quizzes(@RequestAttribute String user, @PathVariable String id, @PathVariable String topic) {
    access.topic(user, id, topic);
    return ok(quizzes.list(user, topic));
  }

  @GetMapping("/quizzes/{id}")
  Row quiz(@RequestAttribute String user, @PathVariable String id) {
    return ok(quizzes.quiz(user, id));
  }

  record Submission(List<QuizService.Answer> answers) {}

  @PostMapping("/quizzes/{id}/submit")
  @ResponseStatus(HttpStatus.CREATED)
  Row submit(@RequestAttribute String user, @PathVariable String id, @RequestBody Submission body) {
    return ok(quizzes.submit(user, id, body.answers()));
  }

  @GetMapping("/quizzes/{id}/attempts")
  Row attempts(@RequestAttribute String user, @PathVariable String id) {
    return ok(quizzes.attempts(user, id));
  }

  @GetMapping("/quizzes/{id}/attempts/{attempt}")
  Row attempt(
      @RequestAttribute String user, @PathVariable String id, @PathVariable String attempt) {
    return ok(quizzes.attempt(user, id, attempt));
  }

  @PostMapping("/exams/{id}/topics/{topic}/flashcards")
  @ResponseStatus(HttpStatus.CREATED)
  Row generateCards(
      @RequestAttribute String user,
      @PathVariable String id,
      @PathVariable String topic,
      @RequestBody(required = false) Generation.Request body) {
    return ok(generation.generate(user, id, topic, body, true));
  }

  @GetMapping("/exams/{id}/topics/{topic}/flashcards")
  Row cards(@RequestAttribute String user, @PathVariable String id, @PathVariable String topic) {
    access.topic(user, id, topic);
    return ok(cards.list(user, topic));
  }

  @GetMapping("/exams/{id}/flashcards/due")
  Row due(
      @RequestAttribute String user,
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
  Row review(@RequestAttribute String user, @PathVariable String id, @RequestBody Row body) {
    return ok(cards.review(user, id, body.str("grade")));
  }
}
