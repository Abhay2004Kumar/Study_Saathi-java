package app.saathi.ai;

import static app.saathi.core.Api.*;

import app.saathi.core.*;
import org.springframework.web.bind.annotation.*;

@RestController
class QuestionController {
  private final Materials materials;

  QuestionController(Materials materials) {
    this.materials = materials;
  }

  record Question(String question, String examId, String category) {}

  @PostMapping("/api/ai/ask")
  Row ask(@RequestAttribute String user, @RequestBody Question body) {
    return ok(materials.ask(user, body.question(), body.examId(), body.category()));
  }
}
