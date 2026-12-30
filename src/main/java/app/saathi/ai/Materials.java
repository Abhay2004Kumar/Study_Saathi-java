package app.saathi.ai;

import static app.saathi.core.Api.*;

import app.saathi.core.*;
import java.util.*;
import org.springframework.stereotype.Service;

@Service
public class Materials {
  private final MaterialRepository documents;
  private final StudyModel ai;

  public Materials(MaterialRepository documents, StudyModel ai) {
    this.documents = documents;
    this.ai = ai;
  }

  public List<Row> search(
      String user, String exam, String category, List<String> ids, String query, int limit) {
    return documents.search(user, exam, category, ids, ai.embed(query), limit);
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

  public record Source(String title, Integer page) {}

  public record MaterialAnswer(String answer, boolean foundInMaterials, List<Source> sources) {}

  public MaterialAnswer ask(String user, String question, String exam, String category) {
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
      throw StudyModel.invalid();
    boolean found = result.path("foundInMaterials").asBoolean() && !docs.isEmpty();
    Set<String> labels = new HashSet<>();
    result.path("usedSourceIds").forEach(v -> labels.add(v.asText()));
    Set<Source> sources = new LinkedHashSet<>();
    if (found)
      for (int i = 0; i < docs.size(); i++)
        if (labels.contains("S" + (i + 1)))
          sources.add(new Source(docs.get(i).str("title"), (Integer) docs.get(i).get("page")));
    return new MaterialAnswer(result.get("answer").asText(), found, List.copyOf(sources));
  }
}
