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
  private final ChatRepository sessions;
  private final ObjectMapper mapper;

  Tutoring(TutorCoach coach, Ownership ownership, ChatRepository sessions, ObjectMapper mapper) {
    this.coach = coach;
    this.ownership = ownership;
    this.sessions = sessions;
    this.mapper = mapper;
  }

  ChatDtos.TutorSession session(String user, String id) {
    Row session = sessions.load(user, id);
    ArrayNode history = mapper.valueToTree(session.get("conversationHistory"));
    var visible = new ArrayList<ChatDtos.TutorMessage>();
    for (var m : history)
      visible.add(new ChatDtos.TutorMessage(m.path("role").asText(), m.path("content").asText()));
    List<String> areas = new ArrayList<>();
    mapper.valueToTree(session.get("weakAreas")).forEach(w -> areas.add(w.asText()));
    return new ChatDtos.TutorSession(
        id,
        user,
        session.str("subject"),
        session.str("topic"),
        session.str("status"),
        session.str("currentConcept"),
        areas,
        session.count("questionCount"),
        LIMIT,
        visible,
        session.instant("createdAt"),
        session.instant("updatedAt"));
  }

  ChatDtos.TutorStart start(String user, String subject, String topic, String documentId) {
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
        sessions.start(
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
    return new ChatDtos.TutorStart(saved.id(), first.text(), 1, LIMIT, "ACTIVE");
  }

  ChatDtos.TutorReply respond(String user, String id, String answer) {
    check(answer != null && !answer.isBlank(), "Answer is required");
    check(answer.length() <= 4000, "Please shorten your message.");
    var session = sessions.load(user, id);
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
        sessions.update(
            user, id, status, concept, history.toString(), weak.toString(), count, previous);
    if (updated == 0) throw new Failure(409, "Session changed. Reload it before replying.");
    var areas = new ArrayList<String>();
    weak.forEach(item -> areas.add(item.asText()));
    return new ChatDtos.TutorReply(message, count, LIMIT, status, areas, turn.graded());
  }

  private static boolean weakContains(ArrayNode areas, String candidate) {
    for (var item : areas) if (item.asText().equalsIgnoreCase(candidate)) return true;
    return false;
  }
}
