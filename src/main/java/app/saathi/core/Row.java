package app.saathi.core;

import java.time.Instant;
import java.util.*;

/** A case-sensitive record for PostgreSQL projections and nested JSON. */
public final class Row extends LinkedHashMap<String, Object> {
  public static Row row(Object... pairs) {
    Row r = new Row();
    for (int i = 0; i < pairs.length; i += 2) r.put((String) pairs[i], pairs[i + 1]);
    return r;
  }

  public Row with(String key, Object value) {
    put(key, value);
    return this;
  }

  public Row only(String... keys) {
    Row r = new Row();
    for (String k : keys) if (containsKey(k)) r.put(k, get(k));
    return r;
  }

  public String str(String key) {
    return get(key) instanceof String s ? s : null;
  }

  public String id() {
    return str("id");
  }

  public String name() {
    return str("name");
  }

  public Instant instant(String key) {
    return (Instant) get(key);
  }

  public double number(String key) {
    return ((Number) get(key)).doubleValue();
  }

  public int count(String key) {
    return ((Number) get(key)).intValue();
  }

  public static String normalize(String s) {
    return s.trim().toLowerCase(Locale.ROOT).replaceAll("\\s+", " ");
  }
}
