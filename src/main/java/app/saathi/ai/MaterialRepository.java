package app.saathi.ai;

import app.saathi.core.*;
import java.util.*;
import org.springframework.stereotype.Repository;

@Repository
class MaterialRepository {
  private final Database db;

  MaterialRepository(Database db) {
    this.db = db;
  }

  public List<Row> search(
      String user, String exam, String category, List<String> ids, String embedding, int limit) {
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
    args.add(embedding);
    args.add(limit);
    return db.list(sql.toString(), args.toArray());
  }
}
