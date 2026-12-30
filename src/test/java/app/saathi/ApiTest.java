package app.saathi;

import static app.saathi.core.Row.row;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;

import com.fasterxml.jackson.databind.*;
import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import java.nio.file.*;
import java.util.*;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.*;
import org.springframework.test.web.servlet.*;

@SpringBootTest(
    properties = {
      "saathi.secret=integration-test-key",
      "saathi.origins=https://study.example",
      "saathi.gemini.key=test",
      "saathi.uploads=target/test-uploads",
      "spring.sql.init.mode=never",
      "springdoc.api-docs.enabled=true",
      "springdoc.swagger-ui.enabled=true"
    })
@AutoConfigureMockMvc
class ApiTest {
  static EmbeddedPostgres postgres;
  static ModelServer model;
  static final int vectorPort = Integer.getInteger("saathi.test.vectorPort", 0);

  @DynamicPropertySource
  static void setup(DynamicPropertyRegistry r) throws Exception {
    model = new ModelServer();
    r.add("spring.flyway.enabled", () -> vectorPort > 0);
    r.add("saathi.gemini.base", model::url);
    if (vectorPort > 0) {
      String password = System.getenv("SAATHI_TEST_DB_PASSWORD");
      if (password != null) r.add("spring.datasource.hikari.password", () -> password);
      if (Boolean.getBoolean("saathi.test.singleConnection")) {
        // PGlite supports one session. Use a session-level migration lock in this fixture only.
        r.add("spring.datasource.hikari.maximum-pool-size", () -> "1");
        r.add("spring.flyway.postgresql.transactional-lock", () -> "false");
      }
      r.add(
          "saathi.database",
          () ->
              "jdbc:postgresql://127.0.0.1:"
                  + vectorPort
                  + "/postgres?user=postgres&sslmode=disable&preferQueryMode=simple");
      return;
    }
    postgres = EmbeddedPostgres.start();
    String url = postgres.getJdbcUrl("postgres", "postgres");
    r.add("saathi.database", () -> url);
  }

  @Autowired MockMvc mvc;
  @Autowired ObjectMapper json;
  @Autowired JdbcTemplate jdbc;

  @BeforeAll
  static void schema(@Autowired JdbcTemplate jdbc) throws Exception {
    if (vectorPort > 0) {
      assertEquals(
          "2",
          jdbc.queryForObject(
              "SELECT version FROM flyway_schema_history WHERE success ORDER BY installed_rank DESC LIMIT 1",
              String.class));
      return;
    }
    String sql = Files.readString(Path.of("src/main/resources/db/migration/V1__prisma_schema.sql"));
    // The bundled PostgreSQL distribution lacks pgvector. Use a test domain for vector literals.

    jdbc.execute(
        sql.replace("CREATE EXTENSION IF NOT EXISTS \"vector\";", "CREATE DOMAIN vector AS text;")
            .replace("vector(3072)", "vector"));
    jdbc.execute(
        """
        CREATE FUNCTION test_distance(text,text) RETURNS double precision LANGUAGE SQL IMMUTABLE AS 'SELECT 0.0::float8';
        CREATE OPERATOR <=> (LEFTARG=text,RIGHTARG=text,FUNCTION=test_distance);
        """);
    var flyway =
        org.flywaydb.core.Flyway.configure()
            .dataSource(jdbc.getDataSource())
            .baselineVersion("1")
            .load();
    flyway.baseline();
    assertEquals(1, flyway.migrate().migrationsExecuted);
    assertEquals(0, flyway.migrate().migrationsExecuted);
    flyway.validate();
  }

  @Test
  void healthAndContracts() throws Exception {
    for (String path :
        List.of("/actuator/health", "/actuator/health/liveness", "/actuator/health/readiness")) {
      var response = mvc.perform(get(path)).andReturn().getResponse();
      assertEquals(200, response.getStatus());
      var health = json.readTree(response.getContentAsByteArray());
      assertEquals("UP", health.path("status").asText());
      assertFalse(health.has("components"));
    }
    assertEquals(401, mvc.perform(get("/actuator/env")).andReturn().getResponse().getStatus());
    var docs = mvc.perform(get("/v3/api-docs")).andReturn().getResponse();
    assertEquals(200, docs.getStatus());
    var schema = json.readTree(docs.getContentAsByteArray());
    assertTrue(schema.path("paths").path("/api/exams").at("/post/security/0").has("bearer"));
    assertFalse(schema.path("paths").path("/api/auth/login").path("post").has("security"));
    assertFalse(schema.toString().contains("passwordHash"));
    assertFalse(schema.toString().contains("filePath"));
    assertTrue(schema.path("components").path("schemas").has("ExamCreate"));
    assertTrue(schema.path("components").path("schemas").has("QuizQuestion"));
  }

  @Test
  void patchAndRequestBoundaries() throws Exception {
    var token = register();
    var created =
        call(
            "POST",
            "exams",
            token,
            row("name", "CS", "description", "Keep", "availableHoursPerDay", 2),
            201);
    String path = "exams/" + created.get("id").asText();
    call("PATCH", path, token, row("userId", "override"), 400);
    call("PATCH", path, token, row("name", null), 400);
    call("PATCH", path, token, row(), 400);
    call(
        "PUT",
        path + "/syllabus",
        token,
        row("subjects", List.of(row("name", "Math", "topics", List.of(row("name", " "))))),
        400);
    var cleared = call("PATCH", path, token, row("availableHoursPerDay", null), 200);
    assertTrue(cleared.get("availableHoursPerDay").isNull());
    assertEquals("Keep", cleared.get("description").asText());
    call(
        "POST",
        "tutoring/session/start",
        token,
        row("subject", "ABC", "topic", "Math", "userId", "other"),
        400);
    call(
        "POST",
        "auth/login",
        null,
        row("email", "user@example.com", "password", "a".repeat(73)),
        401);
  }

  @AfterAll
  static void stop() throws Exception {
    if (postgres != null) postgres.close();
    if (model != null) model.stop();
  }

  JsonNode call(String method, String path, String token, Object body, int status)
      throws Exception {
    var req = request(HttpMethod.valueOf(method), "/api/" + path);
    if (token != null) req.header("Authorization", "Bearer " + token);
    if (body != null)
      req.contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsBytes(body));
    var res = mvc.perform(req).andReturn().getResponse();
    assertEquals(status, res.getStatus(), method + " " + path + " " + res.getContentAsString());
    JsonNode response = json.readTree(res.getContentAsByteArray());
    assertEquals(status < 400, response.path("success").asBoolean());
    return response.path("data");
  }

  @Test
  void bearerAccessAndPreflight() throws Exception {
    var response = mvc.perform(get("/api/auth/me")).andReturn().getResponse();
    assertEquals(401, response.getStatus());
    assertEquals("Bearer", response.getHeader("WWW-Authenticate"));
    assertNull(response.getHeader("Set-Cookie"));
    var error = json.readTree(response.getContentAsByteArray());
    assertFalse(error.get("success").asBoolean());
    assertEquals(error.get("message"), error.get("error"));
    var preflight =
        mvc.perform(
                options("/api/exams")
                    .header("Origin", "https://study.example")
                    .header("Access-Control-Request-Method", "PATCH")
                    .header("Access-Control-Request-Headers", "authorization"))
            .andReturn()
            .getResponse();
    assertEquals(200, preflight.getStatus());
    assertNotNull(preflight.getHeader("Access-Control-Allow-Origin"));
    var token = register();
    var me = call("GET", "auth/me", token, null, 200);
    assertEquals(5, me.size());
    assertTrue(me.has("createdAt"));
    var noExpiry =
        com.auth0
            .jwt
            .JWT
            .create()
            .withClaim("id", me.get("id").asText())
            .sign(com.auth0.jwt.algorithms.Algorithm.HMAC256("integration-test-key"));
    call("GET", "auth/me", noExpiry, null, 401);
  }

  @Test
  void routesMatchExpress(
      @Autowired
          @org.springframework.beans.factory.annotation.Qualifier("requestMappingHandlerMapping")
          org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping
              handlers)
      throws Exception {
    Set<String> actual = new TreeSet<>();
    for (var method : handlers.getHandlerMethods().values()) {
      if (!method.getBeanType().getName().startsWith("app.saathi.")) continue;
      for (var parameter : method.getMethodParameters()) {
        if (parameter.hasParameterAnnotation(
            org.springframework.web.bind.annotation.RequestBody.class)) {
          Class<?> type = parameter.getParameterType();
          assertTrue(
              type.isRecord() || type == app.saathi.exam.ExamDtos.ExamPatch.class,
              method.toString());
        }
      }
      var result = method.getMethod().getGenericReturnType().getTypeName();
      assertFalse(
          result.contains("app.saathi.core.Row")
              || result.contains("JsonNode")
              || result.contains("java.lang.Object"),
          method.toString());
    }
    handlers
        .getHandlerMethods()
        .keySet()
        .forEach(
            mapping -> {
              for (String path : mapping.getPatternValues())
                if (path.startsWith("/api/"))
                  for (var method : mapping.getMethodsCondition().getMethods())
                    actual.add(method + " " + path.replaceAll("\\{[^}]+}", "{}"));
            });
    assertEquals(
        new TreeSet<>(Files.readAllLines(Path.of("src/test/resources/express-routes.txt"))),
        actual);
  }

  @Test
  void validationAndInvalidTokens() throws Exception {
    call("POST", "auth/register", null, row("name", "A", "email", "bad", "password", "123"), 400);
    call(
        "POST",
        "auth/login",
        null,
        row("email", "unknown@example.com", "password", "incorrect"),
        401);
    var expired =
        com.auth0
            .jwt
            .JWT
            .create()
            .withClaim("id", "expired")
            .withExpiresAt(java.time.Instant.EPOCH)
            .sign(com.auth0.jwt.algorithms.Algorithm.HMAC256("integration-test-key"));
    call("GET", "auth/me", expired, null, 401);
    String token = register();
    call("POST", "exams", token, row("name", "A", "examDate", "bad"), 400);
    call("POST", "exams", token, row("name", "A", "availableHoursPerDay", 25), 400);
    call(
        "POST",
        "exams",
        token,
        row("name", "A", "subjects", List.of(row("name", "M"), row("name", "m"))),
        400);
    assertEquals(0, call("GET", "exams", token, null, 200).size());
    call("POST", "documents", token, null, 400);
    call("POST", "exams/syllabus/extract", token, row(), 400);
    call("POST", "ai/ask", token, row(), 400);
    call("POST", "tutoring/session/start", token, row(), 400);
    call("POST", "flashcards/unknown/review", token, row("grade", "BAD"), 400);
    call("PATCH", "study-plan-sessions/unknown", token, row("completed", "true"), 400);
  }

  @Test
  void indexedFormInput() throws Exception {
    var result =
        mvc.perform(
                post("/api/exams")
                    .header("Authorization", "Bearer " + register())
                    .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                    .content("name=Final&subjects[0][name]=Math&subjects[0][topics][0][name]=Sets"))
            .andReturn()
            .getResponse();
    assertEquals(201, result.getStatus());
    assertEquals(
        "Sets",
        json.readTree(result.getContentAsByteArray())
            .at("/data/subjects/0/topics/0/name")
            .asText());
  }

  @Test
  void imageSyllabusUsesOcr() throws Exception {
    var file =
        new org.springframework.mock.web.MockMultipartFile(
            "file", "outline.png", "image/png", new byte[] {1, 2, 3});
    var response =
        mvc.perform(
                multipart("/api/exams/syllabus/extract")
                    .file(file)
                    .header("Authorization", "Bearer " + register()))
            .andReturn()
            .getResponse();
    assertEquals(200, response.getStatus());
    assertEquals(
        "Sets",
        json.readTree(response.getContentAsByteArray())
            .at("/data/subjects/0/topics/0/name")
            .asText());
  }

  String register() throws Exception {
    String email = UUID.randomUUID() + "@example.com";
    var form = row("email", email, "password", "correct-horse", "name", "Sample");
    var user = call("POST", "auth/register", null, form, 201);
    assertFalse(user.has("passwordHash"));
    call("POST", "auth/register", null, form, 400);
    form.remove("name");
    return call("POST", "auth/login", null, form, 200).get("token").asText();
  }

  @Test
  void examsAndPlans() throws Exception {
    call("GET", "health", null, null, 200);
    call("GET", "auth/me", null, null, 401);
    call("GET", "auth/me", "invalid", null, 401);
    String token = register(), other = register();
    assertFalse(call("GET", "auth/me", token, null, 200).has("passwordHash"));
    var subject =
        row(
            "name",
            "Math",
            "topics",
            List.of(row("name", "Sets", "subtopics", List.of(row("name", "Union")))));
    var body =
        row(
            "name",
            "Exam",
            "subjects",
            List.of(subject),
            "availableHoursPerDay",
            1,
            "examDate",
            java.time.LocalDate.now().plusDays(1).toString(),
            "metadata",
            row("board", "CBSE"));
    var exam = call("POST", "exams", token, body, 201);
    String path = "exams/" + exam.path("id").asText();
    assertEquals(1, call("GET", "exams", token, null, 200).at("/0/_count/subjects").asInt());
    call("GET", path, other, null, 404);
    call("PATCH", path, token, row("description", "Test"), 200);
    call("PUT", path + "/syllabus", token, row("subjects", List.of(subject, subject)), 400);
    assertEquals(exam.path("subjects"), call("GET", path, token, null, 200).path("subjects"));
    var updated = call("PUT", path + "/syllabus", token, row("subjects", List.of(subject)), 200);
    assertEquals(exam.at("/subjects/0/topics/0/id"), updated.at("/subjects/0/topics/0/id"));
    assertEquals(
        "NOT_STARTED",
        call("GET", path + "/mastery", token, null, 200).at("/0/mastery/level").asText());
    assertTrue(call("GET", path + "/study-plan", token, null, 200).isNull());
    var plan = call("POST", path + "/study-plan", token, null, 201);
    assertEquals(2, plan.at("/plan/sessions").size());
    String session = "study-plan-sessions/" + plan.at("/plan/sessions/0/id").asText();
    call("PATCH", session, other, row("completed", true), 404);
    assertTrue(
        call("PATCH", session, token, row("completed", true), 200).path("completed").asBoolean());
    call("DELETE", path, token, null, 200);
    call("GET", path, token, null, 404);
  }

  private JsonNode upload(String token, String exam, int expected) throws Exception {
    var file =
        new org.springframework.mock.web.MockMultipartFile(
            "file", "sets.txt", "text/plain", "Exam 2023: What is a set?".getBytes());
    var response =
        mvc.perform(
                multipart("/api/documents")
                    .file(file)
                    .param("examId", exam)
                    .param("title", "Past paper")
                    .param("category", "PYQ")
                    .header("Authorization", "Bearer " + token))
            .andReturn()
            .getResponse();
    assertEquals(expected, response.getStatus(), response.getContentAsString());
    return json.readTree(response.getContentAsByteArray()).path("data");
  }

  private void ready(String path, String token) throws Exception {
    org.awaitility.Awaitility.await()
        .atMost(java.time.Duration.ofSeconds(15))
        .until(
            () ->
                "READY"
                    .equals(
                        call("GET", path + "/status", token, null, 200).path("status").asText()));
  }

  @Test
  void practiceFromAnUploadedPaper() throws Exception {
    var token = register();
    var other = register();
    var structure =
        call("POST", "exams/syllabus/extract", token, row("text", "Mathematics: Sets"), 200);
    var exam =
        call(
            "POST",
            "exams",
            token,
            row("name", "Final", "subjects", structure.get("subjects")),
            201);
    String id = exam.get("id").asText(),
        root = "exams/" + id,
        topic = root + "/topics/" + exam.at("/subjects/0/topics/0/id").asText();
    var document = upload(token, id, 201);
    String doc = "documents/" + document.get("id").asText();
    assertEquals("UPLOADED", document.path("processingStatus").asText());
    upload(token, id, 409);
    upload(other, id, 404);
    ready(doc, token);
    assertEquals(1, call("GET", "documents?examId=" + id, token, null, 200).size());
    call("GET", doc, other, null, 403);
    var detail = call("GET", doc, token, null, 200);
    assertEquals("PYQ", detail.at("/extraction/resourceType").asText());
    assertFalse(detail.has("filePath"));
    assertFalse(detail.has("fileHash"));
    String download = detail.get("downloadUrl").asText();
    assertTrue(download.startsWith("/uploads/"));
    assertEquals(
        404,
        mvc.perform(get(download).header("Authorization", "Bearer " + other))
            .andReturn()
            .getResponse()
            .getStatus());
    assertEquals(
        200,
        mvc.perform(get(download).header("Authorization", "Bearer " + token))
            .andReturn()
            .getResponse()
            .getStatus());
    call("POST", doc + "/retry", token, null, 400);
    jdbc.update(
        "UPDATE \"Document\" SET \"processingStatus\"='FAILED' WHERE id=?",
        document.get("id").asText());
    call("POST", doc + "/retry", token, null, 200);
    ready(doc, token);
    assertEquals(1, call("GET", doc + "/mappings", token, null, 200).size());
    assertEquals(1, call("GET", doc + "/questions", token, null, 200).size());
    var mappings = call("POST", doc + "/map-topics", token, null, 200);
    assertEquals("PENDING_REVIEW", mappings.at("/0/status").asText());
    String mapping = "mappings/" + mappings.at("/0/id").asText();
    call("PATCH", mapping, other, row("status", "CONFIRMED"), 404);
    call("PATCH", mapping, token, row("status", "CONFIRMED"), 200);
    var questions = call("POST", doc + "/analyze-pyq", token, null, 200);
    assertEquals(2023, questions.at("/0/year").asInt());
    assertEquals(
        1,
        call("GET", topic + "/pyq-analysis", token, null, 200)
            .at("/frequency/questionCount")
            .asInt());
    call(
        "PATCH",
        "pyq-questions/" + questions.at("/0/id").asText(),
        token,
        row("status", "REJECTED"),
        200);
    assertEquals(
        0,
        call("GET", topic + "/pyq-analysis", token, null, 200)
            .at("/frequency/questionCount")
            .asInt());
    assertEquals(1, call("GET", topic + "/resources", token, null, 200).path("pyqs").size());
    call("PATCH", doc, token, row("category", "GENERAL"), 200);
    var ask = row("question", "What is a set?", "examId", id);
    assertEquals(1, call("POST", "ai/ask", token, ask, 200).path("sources").size());
    assertFalse(call("POST", "ai/ask", other, ask, 200).path("foundInMaterials").asBoolean());
    var quiz = call("POST", topic + "/quizzes", token, row("difficulty", "hard"), 201);
    assertEquals(1, quiz.path("questions").size());
    assertFalse(quiz.at("/questions/0").has("correctAnswer"));
    String q = "quizzes/" + quiz.get("id").asText();
    call("GET", q, other, null, 404);
    assertFalse(call("GET", q, token, null, 200).at("/questions/0").has("correctAnswer"));
    var answers =
        List.of(row("questionId", quiz.at("/questions/0/id").asText(), "selectedAnswer", "2"));
    var attempt = call("POST", q + "/submit", token, row("answers", answers), 201);
    assertEquals(100, attempt.path("score").asInt());
    assertEquals(
        100, call("GET", topic + "/quizzes", token, null, 200).at("/0/lastAttempt/score").asInt());
    assertEquals(1, call("GET", q + "/attempts", token, null, 200).size());
    assertEquals(
        attempt, call("GET", q + "/attempts/" + attempt.get("id").asText(), token, null, 200));
    assertEquals(
        "STRONG", call("GET", topic + "/mastery", token, null, 200).at("/mastery/level").asText());
    assertEquals(
        0,
        call("POST", q + "/submit", token, row("answers", List.of()), 201).path("score").asInt());
    var cards = call("POST", topic + "/flashcards", token, row(), 201);
    assertEquals(1, cards.size());
    assertEquals(0, call("POST", topic + "/flashcards", token, row(), 201).size());
    assertEquals(1, call("GET", topic + "/flashcards", token, null, 200).size());
    assertEquals(1, call("GET", root + "/flashcards/due", token, null, 200).size());
    String review = "flashcards/" + cards.at("/0/id").asText() + "/review";
    call("POST", review, other, row("grade", "GOOD"), 404);
    assertEquals(
        1, call("POST", review, token, row("grade", "GOOD"), 200).path("intervalDays").asInt());
    assertEquals(0, call("GET", root + "/flashcards/due", token, null, 200).size());
    var request =
        row(
            "documentId",
            document.get("id").asText(),
            "subject",
            "Study Document",
            "topic",
            "Comprehensive Review");
    call("POST", "tutoring/session/start", other, request, 404);
    var session = call("POST", "tutoring/session/start", token, request, 201);
    var tutorPath = "tutoring/session/" + session.get("sessionId").asText();
    assertEquals("Past paper", call("GET", tutorPath, token, null, 200).get("subject").asText());
    call("DELETE", doc, token, null, 200);
    call("POST", tutorPath + "/respond", token, row("answer", "I'm not sure"), 400);
    call("GET", doc, token, null, 404);
  }

  @Test
  void correctionsAndQuestionsAboutEarlierTopicsDoNotDerailAnActiveLesson() throws Exception {
    String token = register();
    var start =
        call(
            "POST",
            "tutoring/session/start",
            token,
            row("subject", "Database systems", "topic", "Comprehensive Review"),
            201);
    String path = "tutoring/session/" + start.path("sessionId").asText();
    var initial = call("GET", path, token, null, 200);
    assertEquals("Normalization", initial.get("currentConcept").asText());
    assertFalse(initial.toString().contains("BCNF"));
    var correction = call("POST", path + "/respond", token, row("answer", "3NF"), 200);
    String text = correction.get("aiMessage").asText();
    assertTrue(text.contains("less restrictive"));
    assertFalse(text.contains("Test the determinant first."));
    assertTrue(text.contains("non-key"));
    assertTrue(text.contains("BCNF"));
    assertTrue(text.contains("prime attribute"));
    assertEquals(2, correction.path("questionCount").asInt());
    var next = call("POST", path + "/respond", token, row("answer", "No"), 200);
    assertTrue(next.get("aiMessage").asText().contains("MemTable"));
    for (String msg :
        List.of(
            "But what was the answer for first question",
            "I mean the superkey question?",
            "What was the answer to question 1?",
            "Can I get a hint?")) {
      var reply = call("POST", path + "/respond", token, row("answer", msg), 200);
      assertFalse(reply.get("graded").asBoolean());
      assertEquals(3, reply.get("questionCount").asInt());
      assertEquals(1, reply.get("weakAreas").size());
      assertTrue(
          reply.get("aiMessage").asText().contains(msg.contains("hint") ? "sorted runs" : "BCNF"));
      assertFalse(reply.get("aiMessage").asText().contains("❓"));
    }
    var stored = call("GET", path, token, null, 200);
    assertEquals("Storage", stored.get("currentConcept").asText());
    assertEquals(13, stored.path("conversationHistory").size());
    assertEquals(text, stored.at("/conversationHistory/2/content").asText());
    assertFalse(stored.toString().contains("LSM tree"));
    var resumed = call("POST", path + "/respond", token, row("answer", "Is it an LSM tree?"), 200);
    assertTrue(resumed.get("graded").asBoolean());
    assertEquals(4, resumed.get("questionCount").asInt());
    assertTrue(resumed.get("aiMessage").asText().startsWith("Correct"));
  }

  @Test
  void existingTextOnlySessionCanReviewItsFirstQuestion() throws Exception {
    var token = register();
    var start =
        call(
            "POST",
            "tutoring/session/start",
            token,
            row("subject", "Database systems", "topic", "Review"),
            201);
    String id = start.path("sessionId").asText();
    var old =
        List.of(
            row("role", "ai", "content", "Overview\n❓ Which form requires a superkey?"),
            row("role", "student", "content", "3NF"),
            row("role", "ai", "content", "Check the rule."),
            row("role", "ai", "content", "Storage\n❓ Which index uses a MemTable?"));
    jdbc.update(
        "UPDATE \"TutorSession\" SET \"conversationHistory\"=?::jsonb,\"questionCount\"=2 WHERE id=?",
        json.writeValueAsString(old),
        id);
    var answer =
        call(
            "POST",
            "tutoring/session/" + id + "/respond",
            token,
            row("answer", "What was the answer for first question?"),
            200);
    assertTrue(answer.get("aiMessage").asText().contains("BCNF"));
    assertEquals(2, answer.get("questionCount").asInt());
    assertFalse(answer.get("graded").asBoolean());
  }

  @Test
  void conversationsAreScopedAndPersisted() throws Exception {
    String token = register(), other = register();
    var exam =
        call(
            "POST",
            "exams",
            token,
            row(
                "name",
                "Final",
                "subjects",
                List.of(row("name", "Math", "topics", List.of(row("name", "Sets"))))),
            201);
    String path = "exams/" + exam.get("id").asText() + "/assistant";
    assertTrue(call("GET", path, token, null, 200).isNull());
    call("POST", path + "/message", other, row("message", "help"), 404);
    var reply = call("POST", path + "/message", token, row("message", "How am I doing?"), 201);
    assertEquals(5, reply.path("toolsUsed").size());
    assertEquals(2, call("GET", path, token, null, 200).path("messages").size());
    var start =
        call("POST", "tutoring/session/start", token, row("subject", "Math", "topic", "Sets"), 201);
    String tutor = "tutoring/session/" + start.get("sessionId").asText();
    call("POST", tutor + "/respond", other, row("answer", "Nothing"), 404);
    for (int count = 2; count <= 6; count++) {
      var turn = call("POST", tutor + "/respond", token, row("answer", "Not sure"), 200);
      assertEquals(count, turn.get("questionCount").asInt());
      assertEquals("ACTIVE", turn.get("sessionStatus").asText());
    }
    var last = call("POST", tutor + "/respond", token, row("answer", "Unsure"), 200);
    assertEquals("COMPLETED", last.path("sessionStatus").asText());
    assertEquals(6, last.path("questionCount").asInt());
    assertTrue(last.path("aiMessage").asText().contains("distinct objects"));
    assertFalse(last.path("aiMessage").asText().contains("❓"));
    var stored = call("GET", tutor, token, null, 200);
    assertEquals(1, stored.path("weakAreas").size());
    assertEquals(last.path("aiMessage"), stored.at("/conversationHistory/12/content"));
    var review =
        call("POST", tutor + "/respond", token, row("answer", "What was the answer to Q2?"), 200);
    assertFalse(review.get("graded").asBoolean());
    assertEquals("COMPLETED", review.path("sessionStatus").asText());
    assertTrue(review.path("aiMessage").asText().contains("distinct objects"));
  }
}
