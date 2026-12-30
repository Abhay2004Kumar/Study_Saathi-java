package app.saathi.documents;

import app.saathi.core.*;
import app.saathi.documents.MappingDtos.*;
import app.saathi.study.ProgressService;
import app.saathi.study.StudyDtos.TopicRef;
import java.util.*;
import org.springframework.stereotype.Service;

@Service
class ResourceService {
  private final MappingRepository repository;
  private final Ownership access;
  private final MappingService service;
  private final ProgressService progress;
  private final ProjectionMapper mapper;

  ResourceService(
      MappingRepository repository,
      Ownership access,
      MappingService service,
      ProgressService progress,
      ProjectionMapper mapper) {
    this.repository = repository;
    this.access = access;
    this.service = service;
    this.progress = progress;
    this.mapper = mapper;
  }

  List<Mapping> map(String user, String id) {
    service.map(access.document(user, id), false);
    return mappings(user, id);
  }

  List<PaperQuestion> analyze(String user, String id) {
    service.map(access.document(user, id), true);
    return questions(user, id);
  }

  List<Mapping> mappings(String user, String id) {
    access.document(user, id);
    return mapper.list(repository.mappings(id), Mapping.class);
  }

  List<PaperQuestion> questions(String user, String id) {
    access.document(user, id);
    return mapper.list(repository.questions(id), PaperQuestion.class);
  }

  Mapping mapping(String user, String id, String status) {
    return mapper.one(repository.review(user, id, status, false), Mapping.class);
  }

  PaperQuestion question(String user, String id, String status) {
    return mapper.one(repository.review(user, id, status, true), PaperQuestion.class);
  }

  Resources resources(String user, String id, String topic) {
    var owned = mapper.one(access.topic(user, id, topic), TopicRef.class);
    var resources = mapper.list(repository.resources(user, topic), Resource.class);
    var notes = new ArrayList<Resource>();
    var pyqs = new ArrayList<Resource>();
    var syllabus = new ArrayList<Resource>();
    for (Resource m : resources) {
      switch (m.document().category()) {
        case "SYLLABUS" -> syllabus.add(m);
        case "PYQ" -> pyqs.add(m);
        default -> notes.add(m);
      }
    }

    return new Resources(owned, notes, pyqs, syllabus);
  }

  PaperAnalysis analysis(String user, String id, String topic) {
    var owned = mapper.one(access.topic(user, id, topic), TopicRef.class);
    return new PaperAnalysis(
        owned,
        progress.importance(user, id, topic),
        mapper.list(repository.analysis(user, topic), AnalyzedQuestion.class));
  }
}
