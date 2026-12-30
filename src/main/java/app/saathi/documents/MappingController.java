package app.saathi.documents;

import static app.saathi.core.Api.*;

import app.saathi.auth.CurrentUser;
import app.saathi.core.*;
import app.saathi.documents.MappingDtos.*;
import app.saathi.documents.MappingDtos.Mapping;
import jakarta.validation.Valid;
import java.util.*;
import java.util.List;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api")
class MappingController {
  private final ResourceService service;

  MappingController(ResourceService service) {
    this.service = service;
  }

  @PostMapping("/documents/{id}/map-topics")
  Response<List<Mapping>> map(@CurrentUser String user, @PathVariable String id) {
    return ok(service.map(user, id));
  }

  @PostMapping("/documents/{id}/analyze-pyq")
  Response<List<PaperQuestion>> analyze(@CurrentUser String user, @PathVariable String id) {
    return ok(service.analyze(user, id));
  }

  @GetMapping("/documents/{id}/mappings")
  Response<List<Mapping>> mappings(@CurrentUser String user, @PathVariable String id) {
    return ok(service.mappings(user, id));
  }

  @GetMapping("/documents/{id}/questions")
  Response<List<PaperQuestion>> questions(@CurrentUser String user, @PathVariable String id) {
    return ok(service.questions(user, id));
  }

  @PatchMapping("/mappings/{id}")
  Response<Mapping> mapping(
      @CurrentUser String user, @PathVariable String id, @Valid @RequestBody ReviewStatus body) {
    return ok(service.mapping(user, id, body.status()));
  }

  @PatchMapping("/pyq-questions/{id}")
  Response<PaperQuestion> question(
      @CurrentUser String user, @PathVariable String id, @Valid @RequestBody ReviewStatus body) {
    return ok(service.question(user, id, body.status()));
  }

  @GetMapping("/exams/{id}/topics/{topic}/resources")
  Response<Resources> resources(
      @CurrentUser String user, @PathVariable String id, @PathVariable String topic) {
    return ok(service.resources(user, id, topic));
  }

  @GetMapping("/exams/{id}/topics/{topic}/pyq-analysis")
  Response<PaperAnalysis> analysis(
      @CurrentUser String user, @PathVariable String id, @PathVariable String topic) {
    return ok(service.analysis(user, id, topic));
  }
}
