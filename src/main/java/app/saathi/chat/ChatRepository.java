package app.saathi.chat;

import app.saathi.core.*;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.*;
import org.springframework.stereotype.Repository;

@Repository
class ChatRepository {
  private final Database db;
  private final ObjectMapper mapper;

  ChatRepository(Database db, ObjectMapper mapper) {
    this.db = db;
    this.mapper = mapper;
  }

  Row assistant(String user, String exam) {
    return db.find(
        "SELECT * FROM \"AssistantSession\" WHERE \"userId\"=? AND \"examId\"=?", user, exam);
  }

  String append(String user, String exam, List<ChatDtos.AssistantMessage> messages) {
    // Append each exchange atomically even when two devices send at the same time.
    var saved =
        db.find(
            """
            INSERT INTO "AssistantSession" (id,"userId","examId",messages,"updatedAt") VALUES (?,?,?,?::jsonb,now())
            ON CONFLICT ("examId","userId") DO UPDATE SET messages="AssistantSession".messages || EXCLUDED.messages,"updatedAt"=now()
            RETURNING id
            """,
            UUID.randomUUID().toString(),
            user,
            exam,
            mapper.valueToTree(messages).toString());

    return saved.id();
  }

  Row load(String user, String id) {
    return db.require(
        "Session not found",
        "SELECT * FROM \"TutorSession\" WHERE id=? AND \"userId\"=?",
        id,
        user);
  }

  Row start(Row values) {
    return db.insert("TutorSession", values);
  }

  int update(
      String user,
      String id,
      String status,
      String concept,
      String history,
      String weak,
      int count,
      String previous) {
    return db.execute(
        """
            UPDATE "TutorSession" SET status=?,"currentConcept"=?,"conversationHistory"=?::jsonb,
              "weakAreas"=?::jsonb,"questionCount"=?,"updatedAt"=now()
            WHERE id=? AND "userId"=? AND "conversationHistory"=?::jsonb
            """,
        status,
        concept,
        history,
        weak,
        count,
        id,
        user,
        previous);
  }
}
