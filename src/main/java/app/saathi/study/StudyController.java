package app.saathi.study;

import static app.saathi.core.Api.*;

import app.saathi.core.*;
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
  Row overview(@RequestAttribute String user, @PathVariable String id) {
    access.exam(user, id);
    return ok(progress.overview(user, id));
  }

  @GetMapping("/exams/{id}/topics/{topic}/mastery")
  Row mastery(@RequestAttribute String user, @PathVariable String id, @PathVariable String topic) {
    access.exam(user, id);
    return ok(
        progress.overview(user, id).stream()
            .filter(p -> p.topic().id().equals(topic))
            .findFirst()
            .orElseThrow(() -> missing("Topic not found in this exam")));
  }

  @GetMapping("/exams/{id}/study-plan")
  Row active(@RequestAttribute String user, @PathVariable String id) {
    access.exam(user, id);
    return ok(plans.active(user, id));
  }

  @PostMapping("/exams/{id}/study-plan")
  @ResponseStatus(HttpStatus.CREATED)
  Row generate(@RequestAttribute String user, @PathVariable String id) {
    return ok(plans.generate(user, id));
  }

  @PatchMapping("/study-plan-sessions/{id}")
  Row complete(@RequestAttribute String user, @PathVariable String id, @RequestBody Row body) {
    check(body.get("completed") instanceof Boolean, "completed must be a boolean");
    return ok(plans.complete(user, id, (boolean) body.get("completed")));
  }
}
