package app.saathi.study;

import static app.saathi.core.Api.*;

import app.saathi.auth.CurrentUser;
import app.saathi.core.*;
import app.saathi.study.StudyDtos.*;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api")
class StudyController {
  private final Ownership access;
  private final ProgressService progress;
  private final PlanService plans;

  StudyController(Ownership access, ProgressService progress, PlanService plans) {

    this.access = access;
    this.progress = progress;
    this.plans = plans;
  }

  @GetMapping("/exams/{id}/mastery")
  Response<List<ProgressService.Progress>> overview(
      @CurrentUser String user, @PathVariable String id) {
    access.exam(user, id);
    return ok(progress.overview(user, id));
  }

  @GetMapping("/exams/{id}/topics/{topic}/mastery")
  Response<ProgressService.Progress> mastery(
      @CurrentUser String user, @PathVariable String id, @PathVariable String topic) {
    access.exam(user, id);
    return ok(progress.masteryFor(user, id, topic));
  }

  @GetMapping("/exams/{id}/study-plan")
  Response<StudyPlan> active(@CurrentUser String user, @PathVariable String id) {
    access.exam(user, id);
    return ok(plans.active(user, id));
  }

  @PostMapping("/exams/{id}/study-plan")
  @ResponseStatus(HttpStatus.CREATED)
  Response<GeneratedPlan> generate(@CurrentUser String user, @PathVariable String id) {
    return ok(plans.generate(user, id));
  }

  @PatchMapping("/study-plan-sessions/{id}")
  Response<PlanSession> complete(
      @CurrentUser String user, @PathVariable String id, @Valid @RequestBody Completion body) {
    return ok(plans.complete(user, id, body.completed()));
  }
}
