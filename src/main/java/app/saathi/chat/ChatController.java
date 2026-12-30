package app.saathi.chat;

import static app.saathi.core.Api.*;

import app.saathi.auth.CurrentUser;
import app.saathi.chat.ChatDtos.*;
import app.saathi.core.*;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api")
class ChatController {
  private final Assistant assistant;
  private final Tutoring tutor;

  ChatController(Assistant assistant, Tutoring tutor) {

    this.assistant = assistant;
    this.tutor = tutor;
  }

  @PostMapping("/tutoring/session/start")
  @ResponseStatus(HttpStatus.CREATED)
  Response<TutorStart> start(@CurrentUser String user, @Valid @RequestBody StartSession body) {
    return ok(tutor.start(user, body.subject(), body.topic(), body.documentId()));
  }

  @GetMapping("/tutoring/session/{id}")
  Response<TutorSession> session(@CurrentUser String user, @PathVariable String id) {
    return ok(tutor.session(user, id));
  }

  @PostMapping("/tutoring/session/{id}/respond")
  Response<TutorReply> respond(
      @CurrentUser String user, @PathVariable String id, @Valid @RequestBody TutorAnswer body) {
    return ok(tutor.respond(user, id, body.answer()));
  }

  @GetMapping("/exams/{id}/assistant")
  Response<AssistantSession> get(@CurrentUser String user, @PathVariable String id) {
    return ok(assistant.session(user, id));
  }

  @PostMapping("/exams/{id}/assistant/message")
  @ResponseStatus(HttpStatus.CREATED)
  Response<AssistantReply> send(
      @CurrentUser String user, @PathVariable String id, @Valid @RequestBody SendMessage body) {
    return ok(assistant.send(user, id, body.message()));
  }
}
