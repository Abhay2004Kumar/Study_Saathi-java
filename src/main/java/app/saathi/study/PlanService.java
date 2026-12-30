package app.saathi.study;

import static app.saathi.core.Api.*;
import static app.saathi.core.Row.row;

import app.saathi.core.*;
import java.sql.PreparedStatement;
import java.time.*;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class PlanService {
  private final Database db;
  private final ProgressService progress;
  private final Clock clock;
  private final JdbcTemplate jdbc;

  PlanService(Database db, ProgressService progress, Clock clock, JdbcTemplate jdbc) {
    this.db = db;
    this.progress = progress;
    this.clock = clock;
    this.jdbc = jdbc;
  }

  private Instant midnight(LocalDate day) {
    return day.atStartOfDay(clock.getZone()).toInstant();
  }

  public Row active(String user, String exam) {
    Row plan =
        db.find("SELECT * FROM \"StudyPlan\" WHERE \"userId\"=? AND \"examId\"=?", user, exam);
    if (plan == null) return null;
    return plan.with(
        "sessions",
        db.list(
            """
            SELECT s.*,json_build_object('id',t.id,'name',t.name) topic FROM "StudyPlanSession" s
            JOIN "Topic" t ON t.id=s."topicId" WHERE s."planId"=? ORDER BY s.date
            """,
            plan.id()));
  }

  public List<Row> today(String user, String exam) {
    return db.list(
        """
        SELECT t.name topic,s."durationMinutes" minutes,s.reason,s.completed FROM "StudyPlanSession" s
        JOIN "StudyPlan" p ON p.id=s."planId" JOIN "Topic" t ON t.id=s."topicId"
        WHERE p."userId"=? AND p."examId"=? AND s.date=?
        """,
        user,
        exam,
        LocalDateTime.ofInstant(midnight(LocalDate.now(clock)), ZoneOffset.UTC));
  }

  @Transactional
  public Row generate(String user, String exam) {
    Row e =
        db.require(
            "Exam not found",
            "SELECT * FROM \"Exam\" WHERE id=? AND \"userId\"=? FOR UPDATE",
            exam,
            user);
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
    db.execute("DELETE FROM \"StudyPlan\" WHERE \"examId\"=? AND \"userId\"=?", exam, user);
    var plan =
        db.insert(
            "StudyPlan",
            row(
                "examId",
                exam,
                "userId",
                user,
                "startDate",
                midnight(start),
                "endDate",
                midnight(end)));
    if (!schedule.sessions().isEmpty())
      jdbc.batchUpdate(
          """
          INSERT INTO "StudyPlanSession" (id,"planId",date,"topicId","durationMinutes","priorityScore",reason) VALUES (?,?,?,?,?,?,?)
          """,
          schedule.sessions(),
          200,
          (PreparedStatement ps, Planner.Session s) -> {
            ps.setString(1, UUID.randomUUID().toString());
            ps.setString(2, plan.id());
            ps.setObject(3, LocalDateTime.ofInstant(midnight(s.day()), ZoneOffset.UTC));
            ps.setString(4, s.topic().id());
            ps.setInt(5, s.minutes());
            ps.setDouble(6, s.topic().priority());
            ps.setString(7, s.topic().reason());
          });
    return row("plan", active(user, exam), "skippedTopicIds", schedule.skippedTopicIds());
  }

  public Row complete(String user, String id, boolean completed) {
    return db.require(
        "Study plan session not found",
        """
        UPDATE "StudyPlanSession" s SET completed=?,"completedAt"=CASE WHEN ? THEN now() AT TIME ZONE 'UTC' ELSE NULL END
        FROM "StudyPlan" p WHERE s.id=? AND s."planId"=p.id AND p."userId"=? RETURNING s.*
        """,
        completed,
        completed,
        id,
        user);
  }
}
