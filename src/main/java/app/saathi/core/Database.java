package app.saathi.core;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.sql.*;
import java.time.*;
import java.util.*;
import java.util.stream.Collectors;
import org.postgresql.util.PGobject;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/** Commands use application-defined identifiers and bind every data value. */
@Repository
public class Database {
  private final JdbcTemplate jdbc;
  private final ObjectMapper json;

  public Database(JdbcTemplate jdbc, ObjectMapper json) {
    this.jdbc = jdbc;
    this.json = json;
  }

  public List<Row> list(String sql, Object... args) {
    return jdbc.query(sql, (rs, i) -> map(rs), args);
  }

  public Row find(String sql, Object... args) {
    var rows = list(sql, args);
    return rows.isEmpty() ? null : rows.get(0);
  }

  public Row require(String error, String sql, Object... args) {
    Row r = find(sql, args);
    if (r == null) throw Api.missing(error);
    return r;
  }

  public int execute(String sql, Object... args) {
    return jdbc.update(sql, args);
  }

  private Row map(ResultSet rs) throws SQLException {
    Row row = new Row();
    var metadata = rs.getMetaData();
    for (int i = 1; i <= metadata.getColumnCount(); i++) {
      Object value = rs.getObject(i);
      if (value instanceof Timestamp)
        value = rs.getObject(i, LocalDateTime.class).toInstant(ZoneOffset.UTC);
      if (value instanceof PGobject pg && pg.getType().startsWith("json")) {
        try {
          value = json.readValue(pg.getValue(), Object.class);
        } catch (JsonProcessingException e) {
          throw new SQLException(e);
        }
      }
      row.put(metadata.getColumnLabel(i), value);
    }
    return row;
  }

  private static String quote(String key) {
    if (!key.matches("[a-zA-Z][a-zA-Z0-9]*"))
      throw new IllegalArgumentException("Invalid SQL identifier");
    return "\"" + key + "\"";
  }

  private Object bind(Object value) {
    if (value instanceof Instant t) return LocalDateTime.ofInstant(t, ZoneOffset.UTC);
    if (value instanceof Map
        || value instanceof Collection
        || value instanceof com.fasterxml.jackson.databind.JsonNode) {
      try {
        var pg = new PGobject();
        pg.setType("jsonb");
        pg.setValue(json.writeValueAsString(value));
        return pg;
      } catch (Exception e) {
        throw new IllegalArgumentException("Invalid JSON value", e);
      }
    }
    return value;
  }

  private static final Set<String> TIMESTAMPED =
      Set.of(
          "User",
          "Exam",
          "Subject",
          "Topic",
          "Subtopic",
          "Document",
          "ResourceExtraction",
          "ResourceTopicMapping",
          "PyqQuestion",
          "Flashcard",
          "TutorSession",
          "AssistantSession",
          "StudyProgress");

  public Row insert(String table, Row values) {
    if (!values.containsKey("id")) values.put("id", UUID.randomUUID().toString());
    if (TIMESTAMPED.contains(table)) values.put("updatedAt", Instant.now());
    String columns = values.keySet().stream().map(Database::quote).collect(Collectors.joining(","));
    String params = String.join(",", Collections.nCopies(values.size(), "?"));
    return find(
        "INSERT INTO " + quote(table) + " (" + columns + ") VALUES (" + params + ") RETURNING *",
        values.values().stream().map(this::bind).toArray());
  }

  public Row update(String table, String id, Row values) {
    if (TIMESTAMPED.contains(table)) values.put("updatedAt", Instant.now());
    String sets =
        values.keySet().stream().map(k -> quote(k) + "=?").collect(Collectors.joining(","));
    List<Object> args = new ArrayList<>();
    values.values().forEach(v -> args.add(bind(v)));
    args.add(id);
    return require(
        table + " not found",
        "UPDATE " + quote(table) + " SET " + sets + " WHERE id=? RETURNING *",
        args.toArray());
  }
}
