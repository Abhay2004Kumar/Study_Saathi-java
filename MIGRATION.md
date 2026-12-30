# Express to Spring Boot migration

## API and implementation map

All paths below start with `/api`. Use `Authorization: Bearer <token>` except for health, registration and login. Successful requests return `success` and either `data` or `message`. Errors include `success: false`, `message` and an `error` alias for older screens. Stack traces stay on the server.

| Area | Methods and paths | Implementation |
| --- | --- | --- |
| Health and accounts | GET /health, POST /auth/register, POST /auth/login, GET /auth/me | auth · HS256 with id, iat and exp. BCrypt cost 10. |
| Exams | GET and POST /exams, GET, PATCH and DELETE /exams/{id} | exam · User-scoped metadata, subject counts and ordered nested reads |
| Syllabus | PUT /exams/{id}/syllabus, POST /exams/syllabus/extract | exam and documents · Atomic reconciliation by ID or sibling name. Extraction returns an unsaved suggestion. |
| Documents | GET and POST /documents, GET, PATCH and DELETE /documents/{id}, GET /documents/{id}/status, POST /documents/{id}/retry | documents · File storage, SHA-256 duplicate detection per user, ingestion and classification |
| Mapping | GET /documents/{id}/mappings, POST /documents/{id}/map-topics, PATCH /mappings/{id} | documents · Validate candidates against the actual syllabus and flag confidence below 0.6 |
| Past exam questions | GET /documents/{id}/questions, POST /documents/{id}/analyze-pyq, PATCH /pyq-questions/{id} | documents · Deduplicate, preserve unknown years, process up to 60 distinct questions |
| Topic analysis | GET /exams/{id}/topics/{topic}/resources and /pyq-analysis under the same topic | documents and study · Group material by category and exclude rejected questions from importance |
| Material search | POST /ai/ask | ai · Filter by account, optional exam and category, rank by cosine distance, resolve only returned source labels |
| Quizzes | GET and POST /exams/{id}/topics/{topic}/quizzes, GET /quizzes/{id} | practice · Generate from mapped material or exam fallback. Answer keys are withheld. |
| Attempts | POST /quizzes/{id}/submit, GET /quizzes/{id}/attempts, GET /quizzes/{id}/attempts/{attempt} | practice · Exact matching, unanswered items count as wrong, score is a percentage |
| Mastery | GET /exams/{id}/mastery, GET /exams/{id}/topics/{topic}/mastery | study · Recency-weighted answer accuracy, 21-day half-life, low confidence below three answers |
| Planning | GET and POST /exams/{id}/study-plan, PATCH /study-plan-sessions/{id} | study · Weighted 30-minute allocation through exam day. Regeneration replaces the prior plan and completion state. |
| Flashcards | GET and POST /exams/{id}/topics/{topic}/flashcards, GET /exams/{id}/flashcards/due, POST /flashcards/{id}/review | practice and study · Additive decks, deduplicated fronts, SM-2 review grades AGAIN, HARD, GOOD, EASY |
| Tutoring | POST /tutoring/session/start, POST /tutoring/session/{id}/respond, GET /tutoring/session/{id} | chat · Use the selected document, give feedback, and answer follow-ups. Complete after six graded attempts. |
| Exam assistant | GET /exams/{id}/assistant, POST /exams/{id}/assistant/message | chat · Persist exchanges, replay 20 messages, call five account-scoped tools, record tools actually used |

## Service boundaries

The application is a layered monolith organized by feature. Controllers accept request DTOs and return typed response records in the shared API envelope. Services coordinate business rules and repositories encapsulate persistence. Spring Security authenticates bearer tokens and provides the current user to controllers. Accounts use Spring Data JPA and MapStruct. Other feature repositories use Spring JDBC for nested projections, locks, batch operations, PostgreSQL JSON and pgvector. Services map those projections to explicit response fields with a separate Jackson mapper. Unknown request fields are rejected. The AI provider implements `StudyModel` and owns the Gemini wire protocol. Shared ownership checks live in `core/Ownership`. Database transactions cover syllabus changes, grading, reviews, plan replacement and mapping replacement. Model calls run outside these write transactions. The assistant uses Gemini function declarations and responses. Account and exam identifiers come from the authenticated request and never from model-generated arguments.

Upload a multipart `file` with `title`, optional `examId` and optional `category` of NOTES, PYQ, SYLLABUS or GENERAL. File types are PDF, TXT, MD, JPEG and PNG up to 10 MiB. The worker reads PDF text by page or uses Gemini OCR for images. It creates overlapping chunks, batches embeddings, classifies the document, extracts structured data and attempts syllabus and past-paper mapping. The user category is independent of the AI suggestion. Optional stage failures can leave a READY document with incomplete AI data. Only FAILED documents can use retry.

### Tutoring sessions

Pass the selected document's ID as `documentId` with `subject` and `topic` on start. The scope stays with the session. Older clients that omit the ID retain account-wide retrieval. The first answer is due at `questionCount=1`. The sixth answer completes the round. Help and review requests return `graded=false` and leave the pending question, counter and weak areas unchanged. Students can review earlier questions after completing the round.

New sessions keep question details inside the existing JSON history. The session endpoint returns just the visible role and content for each message. Older text-only histories are read without rewriting previous messages.

## Compatibility and operating limits

- The original Node service and client remain separate. Existing database writes are shared if both servers point to one database. Back up the database and upload directory together before switching environments.
- Document details now return a relative `downloadUrl` in place of the internal `filePath` and `fileHash`. Resolve it against the server origin. Downloads at `/uploads/{filename}` require the owner’s bearer token. Tutor replies enforce ownership too. Concurrent replies to a stale tutor turn return 409.
- Validation errors can use different text from Joi. Registration and login reject passwords longer than 72 UTF-8 bytes. Planning rejects horizons of ten years or more. The assistant limits each turn to eight exchanges and twelve tool calls.
- The original foreign keys restrict removing subjects with dependent quizzes, flashcards or progress. A conflicting deletion returns 409. Review dependent records before removing those subjects.
- The worker queue is bounded and in memory. Drain active jobs before shutting down. A hard interruption can leave UPLOADED or PROCESSING rows requiring operator review. Uploaded files must remain under the configured storage directory.
- Gemini receives the selected study material and conversation context for AI features. Model access, output quality and quotas depend on the configured account. Generation, OCR, text splitting and prompts can differ from LangChain output. No live Gemini requests are made by the test suite.
- Use `mvn spotless:apply` for formatting. Keep schema changes synchronized across services and refresh the route snapshot after intentional Express API changes.
