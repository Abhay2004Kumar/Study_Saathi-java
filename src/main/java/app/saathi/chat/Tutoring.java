package app.saathi.chat;

import static app.saathi.core.Api.*;
import static app.saathi.core.Row.row;

import app.saathi.core.*;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import java.util.*;
import org.springframework.stereotype.Service;

@Service
class Tutoring {
  private static final int LIMIT = 6;
  private final TutorCoach coach;
  private final Ownership ownership;
  private final Database db;
  private final ObjectMapper mapper;

  Tutoring(TutorCoach coach, Ownership ownership, Database db, ObjectMapper mapper) {
    this.coach = coach;
    this.ownership = ownership;
    this.db = db;
    this.mapper = mapper;
  }

  private Row load(String user, String id) {
    return db.require(
        "Session not found",
        "SELECT * FROM \"TutorSession\" WHERE id=? AND \"userId\"=?",
        id,
        user);
  }

  Row session(String user, String id) {
    Row session = load(user, id);
    ArrayNode history = mapper.valueToTree(session.get("conversationHistory"));
    var visible = mapper.createArrayNode();
    for (var m : history)
      visible
          .addObject()
          .put("role", m.path("role").asText())
          .put("content", m.path("content").asText());
    return session.with("conversationHistory", visible).with("questionLimit", LIMIT);
  }

  Row start(String user, String subject, String topic, String documentId) {
    check(
        subject != null && !subject.isBlank() && topic != null && !topic.isBlank(),
        "Subject and topic are required");
    if (documentId != null) {
      var document = ownership.document(user, documentId);
      check(
          "READY".equals(document.str("processingStatus")),
          "Wait for the document to finish processing.");
      subject = document.str("title");
    }
    var first = coach.start(user, documentId, subject, topic);
    var history = mapper.createArrayNode();
    var opening = history.addObject().put("role", "ai").put("content", first.text());
    opening.set("lesson", mapper.valueToTree(first.next()));
    if (documentId != null) opening.put("documentId", documentId);
    var saved =
        db.insert(
            "TutorSession",
            row(
                "userId",
                user,
                "subject",
                subject,
                "topic",
                topic,
                "currentConcept",
                first.next().concept(),
                "conversationHistory",
                history,
                "questionCount",
                1));
    return row(
        "sessionId",
        saved.id(),
        "aiMessage",
        first.text(),
        "questionCount",
        1,
        "questionLimit",
        LIMIT,
        "sessionStatus",
        "ACTIVE");
  }

  Row respond(String user, String id, String answer) {
    check(answer != null && !answer.isBlank(), "Answer is required");
    check(answer.length() <= 4000, "Please shorten your message.");
    var session = load(user, id);
    int count = session.count("questionCount");
    boolean completed = "COMPLETED".equals(session.str("status"));
    ArrayNode history = mapper.valueToTree(session.get("conversationHistory"));
    ArrayNode weak = mapper.valueToTree(session.get("weakAreas"));
    String previous = history.toString();
    var turn = coach.respond(user, session, history, answer.strip(), count >= LIMIT, completed);
    String message = turn.text();
    String concept = session.str("currentConcept");
    if (turn.weakArea() != null
        && !turn.weakArea().isBlank()
        && !weakContains(weak, turn.weakArea())) weak.add(turn.weakArea());
    if (turn.next() != null) {
      count++;
      concept = turn.next().concept();
    } else if (turn.graded()) {
      completed = true;
      var areas = new LinkedHashSet<String>();
      weak.forEach(item -> areas.add(item.asText()));
      message +=
          "\n\nSession complete · "
              + count
              + " questions answered.\n"
              + (areas.isEmpty()
                  ? "You answered all of them correctly."
                  : "Review: " + String.join(", ", areas));
    }
    history.addObject().put("role", "student").put("content", answer.strip());
    var reply =
        history
            .addObject()
            .put("role", "ai")
            .put("content", message)
            .put("kind", turn.graded() ? "feedback" : "help");
    if (turn.next() != null) reply.set("lesson", mapper.valueToTree(turn.next()));
    String status = completed ? "COMPLETED" : "ACTIVE";
    // Clarifications do not increment the counter. Compare the whole previous transcript to
    // prevent a concurrent help request from silently overwriting another reply.
    int updated =
        db.execute(
            """
            UPDATE "TutorSession" SET status=?,"currentConcept"=?,"conversationHistory"=?::jsonb,
              "weakAreas"=?::jsonb,"questionCount"=?,"updatedAt"=now()
            WHERE id=? AND "userId"=? AND "conversationHistory"=?::jsonb
            """,
            status,
            concept,
            history.toString(),
            weak.toString(),
            count,
            id,
            user,
            previous);
    if (updated == 0) throw new Failure(409, "Session changed. Reload it before replying.");
    return row(
        "aiMessage",
        message,
        "questionCount",
        count,
        "questionLimit",
        LIMIT,
        "sessionStatus",
        status,
        "weakAreas",
        weak,
        "graded",
        turn.graded());
  }

  private static boolean weakContains(ArrayNode areas, String candidate) {
    for (var item : areas) if (item.asText().equalsIgnoreCase(candidate)) return true;
    return false;
  }
}
