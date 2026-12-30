package app.saathi.ai;

import static app.saathi.core.Api.*;
import static app.saathi.core.Row.row;

import app.saathi.core.*;
import java.util.*;
import org.springframework.stereotype.Service;

@Service
public class Materials {
  private final Database db;
  private final Gemini ai;

  public Materials(Database db, Gemini ai) {
    this.db = db;
    this.ai = ai;
  }

  public List<Row> search(
      String user, String exam, String category, List<String> ids, String query, int limit) {
    var sql =
        new StringBuilder(
            """
            SELECT c.content,d.id AS "documentId",d.title,(c.metadata #>> '{loc,pageNumber}')::int AS page
            FROM "DocumentChunk" c JOIN "Document" d ON d.id=c."documentId"
            WHERE d."userId"=?
            """);
    List<Object> args = new ArrayList<>();
    args.add(user);
    if (exam != null && !exam.isBlank()) {
      sql.append(" AND d.\"examId\"=?");
      args.add(exam);
    }
    if (category != null && !category.isBlank()) {
      sql.append(" AND d.category=?");
      args.add(category);
    }
    if (!ids.isEmpty()) {
      sql.append(" AND d.id IN (")
          .append(String.join(",", Collections.nCopies(ids.size(), "?")))
          .append(")");
      args.addAll(ids);
    }
    sql.append(" ORDER BY c.embedding <=> ?::vector NULLS LAST,c.\"chunkIndex\" LIMIT ?");
    args.add(ai.embed(query));
    args.add(limit);
    return db.list(sql.toString(), args.toArray());
  }

  public static String format(List<Row> docs) {
    if (docs.isEmpty()) return "No sources were found in the student's materials.";
    StringBuilder context = new StringBuilder();
    int i = 0;
    for (Row doc : docs) {
      context.append("[S").append(++i).append("] ").append(doc.str("title"));
      if (doc.get("page") != null) context.append(", page ").append(doc.get("page"));
      context.append("\n").append(doc.str("content")).append("\n\n");
    }
    return context.toString();
  }

  public Row ask(String user, String question, String exam, String category) {
    check(question != null && !question.isBlank(), "Please provide a question");
    var docs = search(user, exam, category, List.of(), question, 5);
    var result =
        ai.json(
            """
            Answer the student's question from the numbered sources if possible. Return {answer:string,foundInMaterials:boolean,usedSourceIds:string[]}.
            Include only labels actually used, like S1. If the sources do not contain the answer, return false and an empty list.
            In that case you may give general knowledge only if you clearly say it was absent from uploaded materials.
            Question: %s
            Sources:
            %s
            """
                .formatted(question, format(docs)),
            .2);
    if (!result.path("answer").isTextual() || !result.path("foundInMaterials").isBoolean())
      throw Gemini.invalid();
    boolean found = result.path("foundInMaterials").asBoolean() && !docs.isEmpty();
    Set<String> labels = new HashSet<>();
    result.path("usedSourceIds").forEach(v -> labels.add(v.asText()));
    Set<Row> sources = new LinkedHashSet<>();
    if (found)
      for (int i = 0; i < docs.size(); i++)
        if (labels.contains("S" + (i + 1))) sources.add(docs.get(i).only("title", "page"));
    return row(
        "answer", result.get("answer").asText(), "foundInMaterials", found, "sources", sources);
  }
}
