package app.saathi.documents;

import static app.saathi.core.Api.*;

import app.saathi.ai.StudyModel;
import app.saathi.core.*;
import java.nio.file.Files;
import java.util.*;
import java.util.stream.Collectors;
import org.slf4j.*;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;

@Service
class Processing {
  private final DocumentRepository repository;
  private final DocumentFiles files;
  private final StudyModel ai;
  private final Extraction extraction;
  private final MappingService mappings;
  private static final Logger log = LoggerFactory.getLogger(Processing.class);

  Processing(
      DocumentRepository repository,
      DocumentFiles files,
      StudyModel ai,
      Extraction extraction,
      MappingService mappings) {
    this.repository = repository;
    this.files = files;
    this.ai = ai;
    this.extraction = extraction;
    this.mappings = mappings;
  }

  @Async
  public void run(String id) {
    Row doc = repository.claim(id);
    if (doc == null) return;
    try {
      var pages =
          files.load(doc.str("fileName"), Files.readAllBytes(files.checked(doc.str("filePath"))));
      if (DocumentFiles.extension(doc.str("fileName")).equals(".pdf"))
        repository.updatePages(id, pages.size());
      var chunks = DocumentFiles.split(pages);
      repository.resetChunks(id);
      boolean embed = true;
      for (int offset = 0; offset < chunks.size(); offset += 32) {
        var batch = chunks.subList(offset, Math.min(offset + 32, chunks.size()));
        List<String> vectors = List.of();
        if (embed)
          try {
            vectors = ai.embedBatch(batch.stream().map(DocumentFiles.Page::content).toList());
          } catch (Failure ex) {
            embed = false;
            log.warn("Embedding unavailable for {}", id);
          }
        repository.store(id, offset, batch, vectors);
      }
      if (!chunks.isEmpty()) {
        String text =
            Extraction.truncate(
                chunks.stream()
                    .limit(100)
                    .map(DocumentFiles.Page::content)
                    .collect(Collectors.joining("\n\n")),
                20000);
        optional(id, "extraction", () -> extraction.process(doc, text));
        if (doc.get("examId") != null) {
          optional(id, "mapping", () -> mappings.map(doc, false));
          optional(id, "questions", () -> mappings.map(repository.get(id), true));
        }
      }
      repository.status(id, "READY");
    } catch (Exception ex) {
      log.warn("Processing failed for {} ({})", id, ex.getClass().getSimpleName());
      repository.status(id, "FAILED");
    }
  }

  private void optional(String id, String stage, Runnable task) {
    try {
      task.run();
    } catch (RuntimeException e) {
      log.info("Skipped {} for {} ({})", stage, id, e.getClass().getSimpleName());
    }
  }
}
