package app.saathi.study;

import static app.saathi.core.Api.*;
import static app.saathi.study.Scoring.*;

import app.saathi.core.*;
import java.time.*;
import java.util.*;

final class Planner {
  record Topic(String id, String name, Mastery mastery, Double importance) {
    double priority() {
      return round(.6 * (1 - mastery.score()) + .4 * (importance == null ? .5 : importance));
    }

    boolean mastered() {
      return "STRONG".equals(mastery.level()) && !mastery.lowConfidence();
    }

    String reason() {
      String base =
          switch (mastery.level()) {
            case "NOT_STARTED" -> "Not started yet";
            case "WEAK" -> "Weak area — needs focused practice";
            default -> "Still developing";
          };
      return base
          + (importance != null && importance >= .6 ? " · frequently tested in past papers" : "");
    }
  }

  record Session(LocalDate day, Topic topic, int minutes) {}

  record Schedule(List<Session> sessions, List<String> skippedTopicIds) {}

  private static final int UNIT = 30;

  // Smooth weighted round robin carries the deficit across day boundaries.
  static Schedule build(List<Topic> topics, LocalDate start, LocalDate end, double hours) {
    var skipped = topics.stream().filter(Topic::mastered).map(Topic::id).toList();
    var eligible =
        topics.stream()
            .filter(t -> !t.mastered())
            .sorted(
                Comparator.comparingDouble(Topic::priority)
                    .reversed()
                    .thenComparing(Topic::name, String.CASE_INSENSITIVE_ORDER))
            .toList();
    var sessions = new ArrayList<Session>();
    if (eligible.isEmpty()) return new Schedule(sessions, skipped);
    double total = eligible.stream().mapToDouble(Topic::priority).sum();
    if (total == 0) total = eligible.size();
    int budget = (int) Math.round(hours * 60), cap = Math.max(UNIT, (int) (budget * .65));
    Map<Topic, Double> weights = new HashMap<>();
    for (var day = start; !day.isAfter(end); day = day.plusDays(1)) {
      Map<Topic, Integer> used = new LinkedHashMap<>();
      for (int left = budget; left >= UNIT; left -= UNIT) {
        Topic best = null;
        for (var topic : eligible) {
          if (used.getOrDefault(topic, 0) >= cap) continue;
          double weight = weights.merge(topic, Math.max(.01, topic.priority()), Double::sum);
          if (best == null || weight > weights.get(best)) best = topic;
        }
        if (best == null) break;
        weights.merge(best, -total, Double::sum);
        used.merge(best, UNIT, Integer::sum);
      }
      for (var entry : used.entrySet())
        sessions.add(new Session(day, entry.getKey(), entry.getValue()));
    }
    return new Schedule(sessions, skipped);
  }
}
