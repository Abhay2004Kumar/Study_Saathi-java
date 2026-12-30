package app.saathi.practice;

import app.saathi.core.*;
import java.time.*;
import java.util.*;
import org.springframework.stereotype.Repository;

@Repository
class GenerationRepository {
  private final Database db;

  GenerationRepository(Database db) {
    this.db = db;
  }

  String subtopic(String sub, String topic) {
    return db.require(
            "Subtopic not found under this topic",
            "SELECT name FROM \"Subtopic\" WHERE id=? AND \"topicId\"=?",
            sub,
            topic)
        .name();
  }

  List<String> mappedDocuments(String user, String topic, String sub) {
    return db
        .list(
            """
                SELECT DISTINCT m."documentId" FROM "ResourceTopicMapping" m JOIN "Document" d ON d.id=m."documentId"
                WHERE m."topicId"=? AND (?::text IS NULL OR m."subtopicId"=?) AND m.status!='REJECTED' AND d."userId"=?
                """,
            topic,
            sub,
            sub,
            user)
        .stream()
        .map(m -> m.str("documentId"))
        .toList();
  }

  void lockTopic(String topic) {
    db.require(
        "Topic not found in this exam", "SELECT id FROM \"Topic\" WHERE id=? FOR UPDATE", topic);
  }

  Set<String> existingFronts(String user, String topic) {
    var seen = new HashSet<String>();
    db.list(
            "SELECT \"normalizedFront\" FROM \"Flashcard\" WHERE \"userId\"=? AND \"topicId\"=?",
            user,
            topic)
        .forEach(c -> seen.add(c.str("normalizedFront")));
    return seen;
  }

  Row addCard(Row card) {
    return db.insert("Flashcard", card);
  }

  Row addQuiz(Row quiz) {
    return db.insert("Quiz", quiz);
  }

  Row addQuestion(Row question) {
    return db.insert("QuizQuestion", question);
  }
}
