package app.saathi.chat;

import static app.saathi.core.Api.*;

import app.saathi.core.*;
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
  Row start(@RequestAttribute String user, @RequestBody Row body) {
    return ok(tutor.start(user, body.str("subject"), body.str("topic"), body.str("documentId")));
  }

  @GetMapping("/tutoring/session/{id}")
  Row session(@RequestAttribute String user, @PathVariable String id) {
    return ok(tutor.session(user, id));
  }

  @PostMapping("/tutoring/session/{id}/respond")
  Row respond(@RequestAttribute String user, @PathVariable String id, @RequestBody Row body) {
    return ok(tutor.respond(user, id, body.str("answer")));
  }

  @GetMapping("/exams/{id}/assistant")
  Row get(@RequestAttribute String user, @PathVariable String id) {
    return ok(assistant.session(user, id));
  }

  @PostMapping("/exams/{id}/assistant/message")
  @ResponseStatus(HttpStatus.CREATED)
  Row send(@RequestAttribute String user, @PathVariable String id, @RequestBody Row body) {
    return ok(assistant.send(user, id, body.str("message")));
  }
}
