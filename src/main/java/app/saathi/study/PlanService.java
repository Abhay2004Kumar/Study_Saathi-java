package app.saathi.study;

import static app.saathi.core.Api.*;

import app.saathi.core.*;
import app.saathi.study.StudyDtos.*;
import java.time.*;
import java.util.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class PlanService {
  private final PlanRepository plans;
  private final ProjectionMapper mapper;
  private final ProgressService progress;
  private final Clock clock;

  PlanService(
      PlanRepository plans, ProjectionMapper mapper, ProgressService progress, Clock clock) {
    this.plans = plans;
    this.mapper = mapper;
    this.progress = progress;
    this.clock = clock;
  }

  public boolean exists(String user, String exam) {
    return plans.exists(user, exam);
  }

  public StudyPlan active(String user, String exam) {
    return mapper.one(plans.active(user, exam), StudyPlan.class);
  }

  public List<Row> today(String user, String exam) {
    var midnight = LocalDate.now(clock).atStartOfDay(clock.getZone()).toInstant();
    return plans.today(user, exam, LocalDateTime.ofInstant(midnight, ZoneOffset.UTC));
  }

  @Transactional
  public GeneratedPlan generate(String user, String exam) {
    Row e = plans.lockExam(user, exam);
    check(e.get("examDate") != null, "Set an exam date before generating a study plan");
    check(
        e.get("availableHoursPerDay") != null && e.number("availableHoursPerDay") > 0,
        "Set your available study hours per day before generating a study plan");
    LocalDate start = LocalDate.now(clock),
        end = e.instant("examDate").atZone(clock.getZone()).toLocalDate();
    check(!end.isBefore(start), "This exam date has already passed");
    check(end.isBefore(start.plusYears(10)), "Exam date is too far away to schedule");
    var frequencies = progress.frequencies(user, exam);
    var topics =
        progress.overview(user, exam).stream()
            .map(
                p -> {
                  var f = frequencies.get(p.topic().id());
                  return new Planner.Topic(
                      p.topic().id(), p.topic().name(), p.mastery(), f == null ? null : f.score());
                })
            .toList();
    check(!topics.isEmpty(), "Add a syllabus with topics before generating a study plan");
    var schedule = Planner.build(topics, start, end, e.number("availableHoursPerDay"));

    plans.replace(user, exam, start, end, schedule, clock.getZone());
    return new GeneratedPlan(active(user, exam), schedule.skippedTopicIds());
  }

  public PlanSession complete(String user, String id, boolean completed) {
    return mapper.one(plans.complete(user, id, completed), PlanSession.class);
  }
}
