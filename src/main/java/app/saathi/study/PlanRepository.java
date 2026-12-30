package app.saathi.study;

import static app.saathi.core.Row.row;

import app.saathi.core.*;
import java.sql.PreparedStatement;
import java.time.*;
import java.util.*;
import org.springframework.stereotype.Repository;

@Repository
class PlanRepository {
  private final Database db;
  private final org.springframework.jdbc.core.JdbcTemplate jdbc;

  PlanRepository(Database db, org.springframework.jdbc.core.JdbcTemplate jdbc) {
    this.db = db;
    this.jdbc = jdbc;
  }

  boolean exists(String user, String exam) {
    return db.find("SELECT id FROM \"StudyPlan\" WHERE \"examId\"=? AND \"userId\"=?", exam, user)
        != null;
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

  List<Row> today(String user, String exam, LocalDateTime day) {
    return db.list(
        """
        SELECT t.name topic,s."durationMinutes" minutes,s.reason,s.completed FROM "StudyPlanSession" s
        JOIN "StudyPlan" p ON p.id=s."planId" JOIN "Topic" t ON t.id=s."topicId"
        WHERE p."userId"=? AND p."examId"=? AND s.date=?
        """,
        user,
        exam,
        day);
  }

  Row lockExam(String user, String exam) {
    return db.require(
        "Exam not found",
        "SELECT * FROM \"Exam\" WHERE id=? AND \"userId\"=? FOR UPDATE",
        exam,
        user);
  }

  void replace(
      String user,
      String exam,
      LocalDate start,
      LocalDate end,
      Planner.Schedule schedule,
      ZoneId zone) {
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
                start.atStartOfDay(zone).toInstant(),
                "endDate",
                end.atStartOfDay(zone).toInstant()));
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
            ps.setObject(
                3, LocalDateTime.ofInstant(s.day().atStartOfDay(zone).toInstant(), ZoneOffset.UTC));
            ps.setString(4, s.topic().id());
            ps.setInt(5, s.minutes());
            ps.setDouble(6, s.topic().priority());
            ps.setString(7, s.topic().reason());
          });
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
