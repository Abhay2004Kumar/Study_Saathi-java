package app.saathi.study;

import static app.saathi.core.Api.*;
import static app.saathi.study.Scoring.*;

import app.saathi.core.*;
import java.time.*;
import java.util.*;
import org.springframework.stereotype.Service;

@Service
public class ProgressService {
  private final ProgressRepository repository;
  private final Clock clock;

  public ProgressService(ProgressRepository repository, Clock clock) {
    this.repository = repository;
    this.clock = clock;
  }

  public StudyDtos.TopicRef topic(String user, String exam, String name) {
    var topic = repository.topic(user, exam, name);
    return topic == null ? null : new StudyDtos.TopicRef(topic.id(), topic.name());
  }

  public Progress masteryFor(String user, String exam, String topic) {
    return overview(user, exam).stream()
        .filter(p -> p.topic().id().equals(topic))
        .findFirst()
        .orElseThrow(() -> missing("Topic not found in this exam"));
  }

  public record Progress(StudyDtos.TopicRef topic, Mastery mastery) {}

  public List<Progress> overview(String user, String exam) {
    var topics = repository.topics(user, exam);
    var answers = repository.answers(user, exam);
    Map<String, List<Answer>> grouped = new HashMap<>();
    for (var a : answers)
      grouped
          .computeIfAbsent(a.str("topicId"), k -> new ArrayList<>())
          .add(new Answer((boolean) a.get("isCorrect"), a.instant("completedAt")));
    Instant now = clock.instant();
    return topics.stream()
        .map(
            t ->
                new Progress(
                    new StudyDtos.TopicRef(t.id(), t.name()),
                    mastery(grouped.getOrDefault(t.id(), List.of()), now)))
        .sorted(Comparator.comparingDouble(p -> p.mastery().score()))
        .toList();
  }

  public Map<String, Frequency> frequencies(String user, String exam) {
    var years = repository.years(user, exam);
    Map<String, List<Integer>> grouped = new HashMap<>();
    for (Row q : years)
      grouped
          .computeIfAbsent(q.str("topicId"), k -> new ArrayList<>())
          .add((Integer) q.get("year"));
    Map<String, Frequency> result = new HashMap<>();
    grouped.forEach((k, v) -> result.put(k, frequency(v, Year.now(clock).getValue())));
    return result;
  }

  public Frequency importance(String user, String exam, String topic) {
    return frequencies(user, exam)
        .getOrDefault(topic, frequency(List.of(), Year.now(clock).getValue()));
  }
}
