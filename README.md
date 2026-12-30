# AI Study Saathi · Spring Boot

The Java backend implements the 47 API operations from the sibling Express project. It runs independently of Node, Prisma Client and LangChain. The database schema, JWT claim, bcrypt hashes, multipart fields and JSON envelopes follow the existing frontend contract.

## Run on this Windows workspace

Use Java 17 or newer and Maven 3.9. Run from the **backend-java** directory.

To run with the settings in `backend-java/.env` use

```powershell
mvn.cmd spring-boot:run
```

To share the Express configuration explicitly, use

```powershell
java -jar target/backend-java-1.0.0.jar --express
```

This opt-in command reads backend settings from `../backend/.env` and uses `../backend/uploads` for existing files. It **shares the configured database and files**, including edits and deletes. Stop Express first if using the same port. Use `--server.port=5001` to try a different port. Environment variables already set in your terminal take precedence. Run `mvn.cmd verify` if the JAR is missing or after editing source.

The client base URL is `http://<server>:<PORT>/api`. For the existing port 5000, check `http://localhost:5000/api/health`. Health checks the HTTP process only. A successful login also checks database connectivity. The Expo app reads `EXPO_PUBLIC_API_URL`. On a physical device use an address it can reach.

## Use a separate database

1. Copy `.env.example` to `.env` in this folder. Set a strong random `JWT_SECRET`, a local `POSTGRES_PASSWORD`, and the same password in `DATABASE_URL` with URL encoding. Set `GEMINI_API_KEY` for AI features. Keep secrets out of version control.
2. With Docker running, use `docker compose up -d --wait db`. Compose starts PostgreSQL with pgvector on loopback and persists data in a named volume. If you change `POSTGRES_PORT`, change the URL too.
3. For a fresh empty database, set `DB_MIGRATE=true` and start Spring Boot. Flyway installs the [initial schema](src/main/resources/db/migration/V1__prisma_schema.sql) and [lookup indexes](src/main/resources/db/migration/V2__lookup_indexes.sql). The Java service uses its own uploads directory.

## Existing database

Leave `DB_MIGRATE=false` for an existing Express or Prisma database. Hibernate schema generation and Spring SQL initialization are off. The Java backend works with the existing schema without applying migrations.

To transfer migration ownership to Flyway, first back up the database and uploads, then compare a staging copy with V1, including the vector extension, column types and foreign keys. Resolve any differences. Use the Flyway CLI on that verified copy with its target database and credentials configured separately. Run `flyway -baselineVersion=1 baseline` once to record V1. Enable `DB_MIGRATE=true` and run the app to apply V2 and subsequent versions. Review index build times and schedule the production change during a maintenance window. Never baseline a fresh database. Keep one migration owner per database.

## Build and deploy

```sh
mvn spotless:check verify
java -jar target/backend-java-1.0.0.jar
```

The Java entry point reads the local `.env` and process environment variables. Run `docker build -t saathi-java .` from the repository root. Docker builds the JAR from source with Maven and runs it as an unprivileged user on port 10000 by default. Supply runtime environment variables and a writable persistent volume for `/app/uploads`. Configure the database hostname for the container network. The Compose file runs only the database.

| Setting | Meaning |
| --- | --- |
| DATABASE_URL | Required PostgreSQL URL with credentials, or a PostgreSQL JDBC URL. Use the same database to retain accounts and history. |
| DB_MIGRATE | Defaults to false. Enable for Flyway-managed databases only. Automatic baselining is off. |
| API_DOCS_ENABLED | Defaults to false. Enable locally for `/swagger-ui/index.html` and `/v3/api-docs`. The documentation endpoints are public when enabled. |
| JWT_SECRET | Required. Keep the original value to accept existing HS256 tokens. |
| JWT_EXPIRES_IN | Token lifetime, default `7d`. Supports Spring durations such as `12h`. |
| PORT | Defaults to 3000. The example uses 5000. |
| UPLOAD_DIR | Defaults to `uploads`. Keep original absolute paths accessible if sharing an existing database. |
| CORS_ORIGINS | Comma-separated browser origins, default `*` for Express compatibility. Restrict in production. |
| GEMINI_API_KEY | Enables Gemini. Without it explicit AI calls report 503. Text ingestion can continue without embeddings. |
| GEMINI_MODEL | Defaults to `gemini-3.5-flash-lite`, inherited from Express. |
| GEMINI_EMBEDDING_MODEL | Defaults to `gemini-embedding-2`. The schema requires 3072 values per embedding. Re-embed old content before changing vector spaces. |

Set the JVM time zone to the intended study day, e.g. `-Duser.timezone=Asia/Kolkata` before `-jar`. Prisma timestamps are stored as UTC. The planner groups sessions by local calendar date.

## Release checks

- Configure Render as a Docker web service with this folder as its build context. Leave the root directory blank when deploying the standalone backend-java repository. Set the health check to `/actuator/health/readiness`. This checks application readiness and the database connection. Liveness at `/actuator/health/liveness` is independent of the database. Neither endpoint tests AI availability.
- Keep credentials in runtime secrets. Use a high-entropy JWT signing key and an explicit CORS allowlist. Set request and upload limits at the ingress, including rate limits for login, registration and paid AI calls.
- Use persistent storage for uploads. The asynchronous worker runs inside the application process. Drain jobs before replacing an instance and check incomplete uploads after crashes. Use shared storage and durable job handling before scaling horizontally.
- Confirm that account login, document ingestion, download and syllabus extraction work in staging with the intended model and quota. Monitor logs, health and error rates after rollout.

## Verification

Run `mvn test` as a regular user. The tests use disposable embedded PostgreSQL, a local Gemini HTTP fixture and a test-only distance operator. They never need real AI keys or existing user data. The route test compares Spring mappings with the [Express snapshot](src/test/resources/express-routes.txt).

For an additional real vector run, provide a fresh disposable PostgreSQL-compatible server on loopback with pgvector installed, an empty `postgres` database, and local access for the `postgres` user. Run `mvn test "-Dsaathi.test.vectorPort=54729"`, substituting its port. Set `SAATHI_TEST_DB_PASSWORD` if the test server requires a password. The GitHub Actions workflow runs this mode against pgvector on PostgreSQL 16. This mode creates the full schema and writes fixtures. Use only an isolated instance. For PGlite only, append `"-Dsaathi.test.singleConnection=true"` to use one connection and a session-level Flyway lock. The model fixture is still local.

See [Migration notes](MIGRATION.md) for the feature map, behavior changes and operational limits.
