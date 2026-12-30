package app.saathi.ai;

import static app.saathi.core.Api.*;

import app.saathi.auth.CurrentUser;
import app.saathi.core.*;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.*;

@RestController
class QuestionController {
  private final Materials materials;

  QuestionController(Materials materials) {

    this.materials = materials;
  }

  record Question(
      @jakarta.validation.constraints.NotBlank @jakarta.validation.constraints.Size(max = 10000)
          String question,
      String examId,
      String category) {}

  @PostMapping("/api/ai/ask")
  Response<Materials.MaterialAnswer> ask(
      @CurrentUser String user, @Valid @RequestBody Question body) {
    return ok(materials.ask(user, body.question(), body.examId(), body.category()));
  }
}
