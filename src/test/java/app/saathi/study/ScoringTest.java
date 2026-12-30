package app.saathi.study;

import static app.saathi.core.Row.row;
import static app.saathi.study.Scoring.*;
import static org.junit.jupiter.api.Assertions.*;

import java.time.*;
import java.util.*;
import org.junit.jupiter.api.Test;

class ScoringTest {
  private static final Instant NOW = Instant.parse("2026-01-01T00:00:00Z");

  @Test
  void recentAnswersWeighMore() {
    assertEquals(
        new Mastery(.67, "DEVELOPING", .5, 2, true),
        mastery(
            List.of(new Answer(true, NOW), new Answer(false, NOW.minus(Duration.ofDays(21)))),
            NOW));
  }

  @Test
  void yearsAreUniqueAndMissingYearsCountOnlyTowardVolume() {
    assertEquals(
        new Frequency(.64, "HIGH", List.of(2026), 3),
        frequency(Arrays.asList(2026, null, 2026), 2026));
    assertEquals("NONE", frequency(List.of(), 2026).level());
  }

  @Test
  void repetitionIntervalsResetAfterFailure() {
    var card = row("easeFactor", 2.5, "intervalDays", 0, "repetitions", 0);
    for (int n : new int[] {1, 6, 15}) {
      card = review(card, "GOOD", NOW);
      assertEquals(n, card.count("intervalDays"));
    }
    assertEquals(0, review(card, "AGAIN", NOW).count("repetitions"));
    for (int i = 0; i < 5; i++) card = review(card, "AGAIN", NOW);
    assertEquals(1.3, card.number("easeFactor"));
  }

  @Test
  void plannerAllocatesBudgetAndSkipsOnlyConfidentStrengths() {
    var day = LocalDate.of(2026, 1, 1);
    var topics =
        List.of(
            new Planner.Topic("a", "A", new Mastery(1, "STRONG", 1, 5, false), null),
            new Planner.Topic("b", "B", new Mastery(1, "STRONG", 1, 1, true), null),
            new Planner.Topic("c", "C", new Mastery(.1, "WEAK", .1, 10, false), .95));
    var schedule = Planner.build(topics, day, day.plusDays(1), 2);
    assertEquals(List.of("a"), schedule.skippedTopicIds());
    assertEquals(240, schedule.sessions().stream().mapToInt(Planner.Session::minutes).sum());
    assertEquals("c", schedule.sessions().get(0).topic().id());
  }
}
