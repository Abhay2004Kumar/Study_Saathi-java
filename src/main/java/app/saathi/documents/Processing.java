package app.saathi.documents;

import static app.saathi.core.Api.*;
import static app.saathi.core.Row.row;

import app.saathi.ai.Gemini;
import app.saathi.core.*;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.file.Files;
import java.util.*;
import java.util.stream.Collectors;
import org.slf4j.*;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

@Service
class Processing {
  private final Database db;
  private final DocumentFiles files;
  private final Gemini ai;
  private final Extraction extraction;
  private final MappingService mappings;
  private final TransactionTemplate tx;
  private final ObjectMapper json;
  private static final Logger log = LoggerFactory.getLogger(Processing.class);

  Processing(
      Database db,
      DocumentFiles files,
      Gemini ai,
      Extraction extraction,
      MappingService mappings,
      TransactionTemplate tx,
      ObjectMapper json) {
    this.db = db;
    this.files = files;
    this.ai = ai;
    this.extraction = extraction;
    this.mappings = mappings;
    this.tx = tx;
    this.json = json;
  }

  @Async
  public void run(String id) {
    Row doc =
        db.find(
            """
            UPDATE "Document" SET "processingStatus"='PROCESSING',"updatedAt"=now()
            WHERE id=? AND "processingStatus"='UPLOADED' RETURNING *
            """,
            id);
    if (doc == null) return;
    try {
      var pages =
          files.load(doc.str("fileName"), Files.readAllBytes(files.checked(doc.str("filePath"))));
      if (DocumentFiles.extension(doc.str("fileName")).equals(".pdf"))
        db.update("Document", id, row("pageCount", pages.size()));
      var chunks = DocumentFiles.split(pages);
      db.execute("DELETE FROM \"DocumentChunk\" WHERE \"documentId\"=?", id);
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
        store(id, offset, batch, vectors);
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
          optional(
              id,
              "questions",
              () ->
                  mappings.map(
                      db.require("Document not found", "SELECT * FROM \"Document\" WHERE id=?", id),
                      true));
        }
      }
      status(id, "READY");
    } catch (Exception ex) {
      log.warn("Processing failed for {} ({})", id, ex.getClass().getSimpleName());
      status(id, "FAILED");
    }
  }

  private void store(String id, int offset, List<DocumentFiles.Page> batch, List<String> vectors) {
    tx.executeWithoutResult(
        status -> {
          for (int i = 0; i < batch.size(); i++) {
            var page = batch.get(i);
            db.execute(
                """
                INSERT INTO "DocumentChunk" (id,"documentId",content,"chunkIndex",metadata,embedding) VALUES (?,?,?,?,?::jsonb,?::vector)
                """,
                UUID.randomUUID().toString(),
                id,
                page.content(),
                offset + i,
                json.valueToTree(page.metadata()).toString(),
                vectors.isEmpty() ? null : vectors.get(i));
          }
        });
  }

  private void status(String id, String state) {
    db.execute(
        "UPDATE \"Document\" SET \"processingStatus\"=?,\"updatedAt\"=now() WHERE id=?", state, id);
  }

  private void optional(String id, String stage, Runnable task) {
    try {
      task.run();
    } catch (RuntimeException e) {
      log.info("Skipped {} for {} ({})", stage, id, e.getClass().getSimpleName());
    }
  }
}
