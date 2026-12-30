package app.saathi.study;

import static app.saathi.core.Api.*;
import static app.saathi.core.Row.row;

import app.saathi.core.*;
import java.time.*;
import java.time.temporal.ChronoUnit;
import java.util.*;

public final class Scoring {
  private Scoring() {}

  public record Mastery(
      double score, String level, double accuracy, int attemptCount, boolean lowConfidence) {}

  public record Frequency(double score, String level, List<Integer> yearsSeen, int questionCount) {}

  public record Answer(boolean correct, Instant completedAt) {}

  static double round(double n) {
    return Math.round(n * 100) / 100.0;
  }

  static Mastery mastery(List<Answer> answers, Instant now) {
    if (answers.isEmpty()) return new Mastery(0, "NOT_STARTED", 0, 0, true);
    double total = 0, weighted = 0, correct = 0;
    for (var answer : answers) {
      double days =
          Math.max(0, Duration.between(answer.completedAt(), now).toMillis() / 86400000.0);
      double weight = Math.pow(.5, days / 21);
      total += weight;
      if (answer.correct()) {
        correct++;
        weighted += weight;
      }
    }
    double score = total == 0 ? 0 : round(weighted / total);
    return new Mastery(
        score,
        score >= .8 ? "STRONG" : score >= .5 ? "DEVELOPING" : "WEAK",
        round(correct / answers.size()),
        answers.size(),
        answers.size() < 3);
  }

  public static Frequency frequency(List<Integer> years, int currentYear) {
    if (years.isEmpty()) return new Frequency(0, "NONE", List.of(), 0);
    var unique = years.stream().filter(Objects::nonNull).distinct().sorted().toList();
    double recency =
        unique.stream()
            .mapToDouble(y -> Math.pow(.5, Math.max(0, currentYear - y) / 3.0))
            .average()
            .orElse(0);
    double score =
        round(
            .3 * Math.min(1, years.size() / 5.0)
                + .4 * recency
                + .3 * Math.min(1, unique.size() / 5.0));
    return new Frequency(
        score, score >= .6 ? "HIGH" : score >= .3 ? "MEDIUM" : "LOW", unique, years.size());
  }

  public static Row review(Row card, String grade, Instant now) {
    int q =
        switch (grade == null ? "" : grade) {
          case "AGAIN" -> 0;
          case "HARD" -> 3;
          case "GOOD" -> 4;
          case "EASY" -> 5;
          default -> throw bad("grade must be one of: AGAIN, HARD, GOOD, EASY");
        };
    double ease = Math.max(1.3, card.number("easeFactor") + (.1 - (5 - q) * (.08 + (5 - q) * .02)));
    int repetitions = q < 3 ? 0 : card.count("repetitions") + 1;
    int previous = card.count("intervalDays");
    int days =
        repetitions <= 1
            ? 1
            : repetitions == 2
                ? 6
                : Math.toIntExact(Math.round((previous == 0 ? 6 : previous) * ease));
    return row(
        "easeFactor",
        round(ease),
        "intervalDays",
        days,
        "repetitions",
        repetitions,
        "dueAt",
        now.plus(days, ChronoUnit.DAYS),
        "lastReviewedAt",
        now);
  }
}
