package app.saathi.practice;

import static app.saathi.core.Api.*;

import app.saathi.core.*;
import app.saathi.study.Scoring;
import java.time.Clock;
import java.util.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class Flashcards {

  private final FlashcardRepository cards;
  private final Clock clock;
  private final ProjectionMapper mapper;

  Flashcards(FlashcardRepository cards, Clock clock, ProjectionMapper mapper) {
    this.cards = cards;
    this.clock = clock;
    this.mapper = mapper;
  }

  List<PracticeDtos.Flashcard> list(String user, String topic) {
    return mapper.list(cards.list(user, topic), PracticeDtos.Flashcard.class);
  }

  public List<PracticeDtos.Flashcard> due(String user, String exam, int limit) {
    return mapper.list(
        cards.due(user, exam, limit == 0 ? 50 : Math.max(1, Math.min(limit, 200))),
        PracticeDtos.Flashcard.class);
  }

  @Transactional
  public PracticeDtos.Flashcard review(String user, String id, String grade) {
    check(
        grade != null && Set.of("AGAIN", "HARD", "GOOD", "EASY").contains(grade),
        "grade must be one of: AGAIN, HARD, GOOD, EASY");

    var card = cards.lock(user, id);
    return mapper.one(
        cards.update(id, Scoring.review(card, grade, clock.instant())),
        PracticeDtos.Flashcard.class);
  }
}
