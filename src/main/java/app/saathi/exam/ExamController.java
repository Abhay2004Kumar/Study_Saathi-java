package app.saathi.exam;

import static app.saathi.core.Api.*;

import app.saathi.core.*;
import com.fasterxml.jackson.databind.JsonNode;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/exams")
class ExamController {
  private final ExamService exams;

  ExamController(ExamService exams) {
    this.exams = exams;
  }

  @PostMapping
  @ResponseStatus(HttpStatus.CREATED)
  Row create(@RequestAttribute String user, @RequestBody JsonNode body) {
    return ok(exams.create(user, body));
  }

  @GetMapping
  Row list(@RequestAttribute String user) {
    return ok(exams.list(user));
  }

  @GetMapping("/{id}")
  Row get(@RequestAttribute String user, @PathVariable String id) {
    return ok(exams.get(user, id));
  }

  @PatchMapping("/{id}")
  Row update(@RequestAttribute String user, @PathVariable String id, @RequestBody JsonNode body) {
    return ok(exams.update(user, id, body));
  }

  @PutMapping("/{id}/syllabus")
  Row replace(@RequestAttribute String user, @PathVariable String id, @RequestBody JsonNode body) {
    check(body.size() == 1 && body.path("subjects").isArray(), "subjects must be an array");
    return ok(exams.replace(user, id, body.get("subjects")));
  }

  @DeleteMapping("/{id}")
  Row delete(@RequestAttribute String user, @PathVariable String id) {
    exams.delete(user, id);
    return message("Exam deleted successfully");
  }
}
