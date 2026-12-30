package app.saathi.exam;

import static app.saathi.core.Api.*;

import app.saathi.auth.CurrentUser;
import app.saathi.core.*;
import app.saathi.exam.ExamDtos.*;
import jakarta.validation.Valid;
import java.util.List;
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
  Response<ExamDetails> create(@CurrentUser String user, @Valid @RequestBody ExamCreate body) {
    return ok(exams.create(user, body));
  }

  @GetMapping
  Response<List<ExamSummary>> list(@CurrentUser String user) {
    return ok(exams.list(user));
  }

  @GetMapping("/{id}")
  Response<ExamDetails> get(@CurrentUser String user, @PathVariable String id) {
    return ok(exams.get(user, id));
  }

  @PatchMapping("/{id}")
  Response<ExamDetails> update(
      @CurrentUser String user, @PathVariable String id, @Valid @RequestBody ExamPatch body) {
    return ok(exams.update(user, id, body));
  }

  @PutMapping("/{id}/syllabus")
  Response<ExamDetails> replace(
      @CurrentUser String user, @PathVariable String id, @Valid @RequestBody Syllabus body) {
    return ok(exams.replace(user, id, body.subjects()));
  }

  @DeleteMapping("/{id}")
  Message delete(@CurrentUser String user, @PathVariable String id) {
    exams.delete(user, id);
    return message("Exam deleted successfully");
  }
}
