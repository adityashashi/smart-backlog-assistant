# 02 — Build and runtime stack

Researched 2026-12-18. Versions come from the registries themselves (Maven Central `maven-metadata.xml`, the npm registry, Docker Hub tags API, the Adoptium API, start.spring.io metadata), plus the official docs where noted. The Anthropic Java SDK is covered in a separate file. Only the Jackson and OkHttp interactions are flagged here.

Scope reminder: 200–500 LOC, 8–12 h, reviewers run `docker compose up` (D-08), no DB (D-09). Every choice below is the boring default.

---

## 1. Java version and Docker base images

**Recommendation:** Target **Java 25 (LTS)**. Build in `maven:3.10.3-eclipse-temurin-25` and run on `eclipse-temurin:25-jre`.

- Adoptium lists LTS releases `[8, 11, 17, 21, 25]`, with `most_recent_lts: 25` and `most_recent_feature_release: 27`. The latest Temurin 25 build is `25.0.5.1+2-LTS` (2026-11-18). Source: https://api.adoptium.net/v3/info/available_releases and https://api.adoptium.net/v3/assets/latest/25/hotspot
- Spring Boot 4.2 "requires at least Java 17 and is compatible with versions up to and including Java 27". Source: https://docs.spring.io/spring-boot/system-requirements.html
- start.spring.io offers Java `27, 25, 21, 17`. Source: https://start.spring.io (metadata API)
- Why 25 over 21: 25 is the current LTS and supported end to end. Reviewers never install a JDK on the Docker path, so the newer version costs nothing. Java 21 adds nothing we need. The only risk is tooling lag (formatter, Mockito agent), and Spotless/palantir and Boot 4.2 already track 25.
- Docker Hub tags (verified via `hub.docker.com/v2/repositories/library/<img>/tags`):
  - Runtime: `eclipse-temurin:25-jre` (Ubuntu noble), or pin `eclipse-temurin:25.0.5.1_2-jre-noble`. `25-jre-alpine` also exists. Prefer noble (glibc) to avoid musl surprises.
  - Build: `maven:3.10.3-eclipse-temurin-25` (pushed 2026-12-17). `-alpine` and `-noble` variants also exist.
  - Frontend build: `node:24-alpine` (24.24.0). It matches the dev machine's Node 24. Node 26 "Lithium" is now Active LTS and Node 24 "Krypton" is maintenance LTS (https://nodejs.org/dist/index.json). Either works, since Vite 8 needs `^20.19.0 || >=22.12.0` and Vitest 5 needs `^22.12 || ^24 || >=26`.

## 2. Spring Boot version, starters, 4.x changes

**Recommendation:** Use **Spring Boot 4.2.1** with `spring-boot-starter-webmvc`, `-validation`, `-actuator` (health only, optional) and `spring-boot-configuration-processor`, plus their `-test` companions.

- 4.2.1 is the latest release on Maven Central (`<release>4.2.1</release>`, lastUpdated 2026-12-17), and start.spring.io's default boot version is `4.2.1`. Sources: https://repo1.maven.org/maven2/org/springframework/boot/spring-boot/maven-metadata.xml and https://start.spring.io. The docs site still labels 4.2.0 as current (published 2026-11). No 4.2.1 blog post was found in search, so treat 4.2.1 as the day-old patch release.
- Managed versions in `spring-boot-dependencies-4.2.1.pom`: Spring Framework 7.1.1, Tomcat 11.0.30, Jackson 3 BOM 3.1.9, **Jackson 2 BOM 2.21.9**, JUnit Jupiter 6.1.3, AssertJ 3.27.7, Mockito 5.24.0, Logback 1.6.8, JSpecify 1.0.1, Jetty 12.1.16, Kotlin 2.4.21. Source: https://repo1.maven.org/maven2/org/springframework/boot/spring-boot-dependencies/4.2.1/spring-boot-dependencies-4.2.1.pom
- **Starters.** Boot 4 renamed and modularised them. This is what start.spring.io generates for `web,validation,actuator,configuration-processor` (I generated it and checked the output):
  - `spring-boot-starter-webmvc` (was `-web`; the old name is deprecated)
  - `spring-boot-starter-validation`
  - `spring-boot-starter-actuator`. Optional; use it only to expose `/actuator/health`. Drop it if LOC or dependencies feel heavy.
  - `spring-boot-configuration-processor`, wired as an `annotationProcessorPaths` entry on `maven-compiler-plugin`. It gives IDE metadata for our `@ConfigurationProperties` (model, mock flag, limits).
  - Test companions: `spring-boot-starter-webmvc-test`, `-validation-test`, `-actuator-test`. "Each starter has a test starter companion." Source: https://github.com/spring-projects/spring-boot/wiki/Spring-Boot-4.0-Migration-Guide
  - Not needed: `spring-boot-starter-restclient`, since the Anthropic SDK has its own HTTP client.
- **Boot 4.x changes that matter here:**
  - **Jackson 3 is the default.** "Jackson 3 uses new group IDs and package names with `com.fasterxml.jackson` becoming `tools.jackson`", except that `jackson-annotations` keeps the old group and package. `spring.jackson.read/write.*` moved to `spring.jackson.json.read/write.*`. Inject `tools.jackson.databind.json.JsonMapper`, not `ObjectMapper`. (Migration guide, above.) UNVERIFIED: Jackson 3 exceptions are unchecked, which makes CLI JSON writing tidier.
  - `@MockBean` and `@SpyBean` are removed. Use `@MockitoBean` and `@MockitoSpyBean`. (Migration guide.)
  - JSpecify nullability annotations run throughout Boot 4 and Framework 7. Optional for us: a single `@NullMarked` `package-info.java` per package is cheap, but skip it if we count LOC.
  - `@WebMvcTest` moved to `org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest` (checked in `spring-boot-webmvc-test-4.2.1.jar`).
- **FLAG: Jackson 2 vs Jackson 3 (for the SDK agent to confirm).** `anthropic-java-core:3.24.0` declares Jackson **2.18.13** (`com.fasterxml.jackson.*`), plus `jackson-module-kotlin` and `jsonschema-module-jackson:4.38.0`. Source: https://repo1.maven.org/maven2/com/anthropic/anthropic-java-core/3.24.0/anthropic-java-core-3.24.0.pom
  - No package clash: Jackson 3 lives in `tools.jackson.*`, Jackson 2 in `com.fasterxml.jackson.*`, so both coexist on the classpath.
  - **But** Boot's BOM imports `jackson-2-bom:2.21.9`. With `spring-boot-starter-parent`, Maven will **upgrade the SDK's Jackson 2 from 2.18.13 to 2.21.9**. `jackson-annotations` resolves to `2.21` under both BOMs, so that part is aligned. The SDK agent should check whether the SDK's runtime Jackson-version compatibility check accepts 2.21.x. If it doesn't, pin `<jackson-2-bom.version>2.18.13</jackson-2-bom.version>` in `<properties>`.
  - Similarly, Boot manages Kotlin stdlib at 2.4.21, which the SDK uses transitively. A minor-version bump should be safe, but confirm it on the SDK side.

## 3. Maven vs Gradle

**Recommendation:** Use **Maven** (`./mvnw`, wrapper 3.3.4, Maven **3.10.3**). Generate the project, wrapper included, from start.spring.io with `curl`. No JDK is needed.

- Why Maven: reviewers can read `pom.xml` without knowing a DSL. There's no daemon or Gradle cache, and the `maven:*` Docker images are official. Gradle 9.9.4 (https://services.gradle.org/versions/current) is fine but brings Groovy/Kotlin DSL and a larger wrapper.
- Maven 3.10.3 (2026-12-07) is the newest GA. 3.9.16 is still maintained, and 4.0.0 is still RC (`4.0.0-rc-7`). Source: https://maven.apache.org/docs/history.html. Boot 4.2 needs Maven 3.6.3 or later.
- start.spring.io currently writes `wrapperVersion=3.3.4`, `distributionType=only-script` and Maven **3.10.2** into `.mvn/wrapper/maven-wrapper.properties`. Bump the URL to 3.10.3 by hand. "only-script" means no `maven-wrapper.jar` gets committed.

Exact commands, run from the repo root (both verified except where noted):

```bash
# A) Preferred: Initializr generates pom + mvnw + .mvn/ (no JDK, no Docker)
curl -s https://start.spring.io/starter.zip \
  -d type=maven-project -d bootVersion=4.2.1 -d javaVersion=25 \
  -d groupId=dev.sattwik -d artifactId=backlog-assistant -d name=backlog-assistant \
  -d packageName=dev.sattwik.backlog \
  -d dependencies=web,validation,actuator,configuration-processor \
  -o /tmp/backend.zip && unzip -q /tmp/backend.zip -d backend && rm /tmp/backend.zip
sed -i '' 's/apache-maven-3.10.2/apache-maven-3.10.3/g' backend/.mvn/wrapper/maven-wrapper.properties   # macOS sed

# B) Alternative: (re)generate only the wrapper via Docker (not executed in this research)
docker run --rm -v "$PWD/backend":/w -w /w maven:3.10.3-eclipse-temurin-25 \
  mvn -N -q wrapper:wrapper -Dmaven=3.10.3
```

Commit `mvnw`, `mvnw.cmd`, `.mvn/wrapper/maven-wrapper.properties`, plus the generated `.gitattributes`, which keeps `mvnw` line endings LF. Strip the empty `<licenses>`, `<developers>` and `<scm>` blocks Initializr adds.

## 4. Web layer: upload, validation, errors, CORS, logging

**Recommendation:** Use `@RequestPart MultipartFile` plus a text field, raise the multipart limits, and add one `@RestControllerAdvice extends ResponseEntityExceptionHandler` that returns `ProblemDetail`. Skip CORS by using the Vite proxy. Use ECS structured logging with an MDC `requestId` filter.

**Multipart.** Defaults in Boot 4.2.1 metadata (checked in `spring-boot-servlet-4.2.1.jar`): `spring.servlet.multipart.max-file-size=1MB`, `max-request-size=10MB`, `enabled=true`. Tomcat's `server.tomcat.max-swallow-size=2MB` (checked in `spring-boot-tomcat-4.2.1.jar`).

```yaml
spring:
  servlet.multipart: { max-file-size: 5MB, max-request-size: 6MB }
  mvc.problemdetails.enabled: true   # default false; makes Spring's own MVC exceptions render RFC 9457
server.tomcat.max-swallow-size: 6MB  # so oversize uploads get a clean 413, not a reset connection
```

```java
@PostMapping(path = "/api/analyze", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
AnalysisResult analyze(@RequestPart(name = "notes", required = false) MultipartFile notes,
                       @RequestPart(name = "notesText", required = false) @Size(max = 100_000) String notesText,
                       @RequestPart(name = "backlog", required = false) MultipartFile backlog) { ... }
```

- Check `notes.getContentType()`, `getOriginalFilename()` and `isEmpty()` yourself. Throw a domain `InvalidInputException` for the error case "neither notes nor notesText given".
- **Validation.** Jakarta Validation comes from `spring-boot-starter-validation`. Use `@Valid` on `@RequestBody` records, plus constraint annotations directly on handler parameters. Framework 6.1+ built-in method validation raises `HandlerMethodValidationException`. Also validate the *AI output* records with the same annotations (`@NotBlank` title, `@Size(min=1)` acceptance criteria) through an injected `Validator`. This is part of the "basic error handling" story.
- **Errors.** In spring-webmvc 7.1.1, `ResponseEntityExceptionHandler` already handles `MaxUploadSizeExceededException` (→ 413 `CONTENT_TOO_LARGE`), `MissingServletRequestPartException`, `MethodArgumentNotValidException` and `HandlerMethodValidationException` (checked in the jar). So:

```java
@RestControllerAdvice
class ApiErrors extends ResponseEntityExceptionHandler {
  @ExceptionHandler(InvalidInputException.class)
  ProblemDetail badInput(InvalidInputException e) {
    var pd = ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, e.getMessage());
    pd.setTitle("Invalid input"); return pd;
  }
  @ExceptionHandler(AiServiceException.class)   // wraps SDK errors, timeouts, schema-invalid output
  ProblemDetail ai(AiServiceException e) {
    var pd = ProblemDetail.forStatusAndDetail(HttpStatus.BAD_GATEWAY, e.getMessage());
    pd.setTitle("AI service error"); pd.setProperty("retryable", e.retryable()); return pd;
  }
}
```

- **CORS.** Don't configure it. In dev, Vite proxies `/api` to `:8080` (see section 8). In Docker, Spring serves the UI from the same origin (section 9). If a reviewer runs the UI elsewhere, the fallback is `@CrossOrigin("http://localhost:5173")` on the controller, or a `WebMvcConfigurer.addCorsMappings`.
- **Structured logging.** Built into Boot (4.2.0 docs): set `logging.structured.format.console` to `ecs`, `gelf` or `logstash`, and "this format also adds every key value pair contained in the MDC to the JSON object". Source: https://docs.spring.io/spring-boot/reference/features/logging.html
  - Recommendation: keep human-readable console logs by default. Enable JSON in Docker through an env var: `LOGGING_STRUCTURED_FORMAT_CONSOLE=ecs`.
  - Add a ~15-line `OncePerRequestFilter` that puts `requestId` (taken from an incoming `X-Request-Id` header, or a fresh UUID) into MDC, echoes it in the response header, and clears it in `finally`.
  - Log pipeline steps at INFO: input sizes, model, token usage, latency, and validation outcome. This satisfies "basic logging or output that shows the process". Never log the API key or full documents.

## 5. CLI mode

**Recommendation:** Use a plain **`ApplicationRunner` under a `cli` profile**, with `WebApplicationType.NONE` chosen in `main()`. No extra dependency. Use the `--key=value` syntax.

- Spring's `ApplicationArguments` parses option args only as `--name=value` (or a bare `--flag`). `--input notes.md`, with a space, makes `notes.md` a *non-option* arg. So document `java -jar app.jar --input=notes.md --backlog=backlog.json --out=out/`. (Option args also land in the `Environment` as properties. That's harmless.)
- If the space-separated form is a hard requirement, use **picocli 4.7.7** (https://repo1.maven.org/maven2/info/picocli/picocli/maven-metadata.xml) inside the runner. It adds about 1 dependency and ~10 LOC. Not worth it here.
- Reject **Spring Shell 4.0.4**: it's an interactive REPL framework, too heavy for a one-shot batch command.
- `spring.main.web-application-type` exists in the 4.2.1 metadata, with no fixed default (deduced). Setting it programmatically avoids needing a profile flag on the command line:

```java
public static void main(String[] args) {
  boolean cli = Arrays.stream(args).anyMatch(a -> a.startsWith("--input"));
  new SpringApplicationBuilder(BacklogAssistantApplication.class)
      .web(cli ? WebApplicationType.NONE : WebApplicationType.SERVLET)
      .profiles(cli ? "cli" : "web")
      .run(args);
}

@Component @Profile("cli")
class CliRunner implements ApplicationRunner, ExitCodeGenerator {
  private int exit = 0;
  public void run(ApplicationArguments a) {
    // read a.getOptionValues("input"), "backlog", "out"; call the same BacklogPipeline as the controller;
    // write out/stories.json + out/stories.md; on failure log + set exit = 1/2
  }
  public int getExitCode() { return exit; }
}
// main: System.exit(SpringApplication.exit(ctx)) after run() when cli, so the exit code propagates.
```

- `application-cli.yml`: `spring.main.banner-mode: off`, plus quieter logging so stdout carries only the progress lines.
- Docker: `docker compose run --rm app --input=/data/notes.md --backlog=/data/backlog.json --out=/data/out` with `./samples:/data` mounted.

## 6. PDF text extraction

**Recommendation:** If we extract locally, use **Apache PDFBox 3.0.8**: `Loader.loadPDF(byte[])` plus `PDFTextStripper`. The file `03`/SDK research decides native PDF-to-Claude vs local extraction.

- Latest is `3.0.8` (lastUpdated 2026-07-15); no 4.x GA on Central. Source: https://repo1.maven.org/maven2/org/apache/pdfbox/pdfbox/maven-metadata.xml. Runtime deps are `pdfbox-io`, `fontbox` and `commons-logging`. BouncyCastle is optional, needed only for encrypted PDFs.
- Apache Tika 4.3.0 exists but is far heavier. Skip it.

```java
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;

static String extractText(byte[] pdf) throws IOException {
  try (PDDocument doc = Loader.loadPDF(pdf)) {          // PDFBox 3.x API (2.x used PDDocument.load)
    if (doc.isEncrypted()) throw new InvalidInputException("Encrypted PDFs are not supported");
    var stripper = new PDFTextStripper();
    stripper.setSortByPosition(true);                   // better reading order for multi-column notes
    return stripper.getText(doc).strip();
  }
}
```

If the result is blank, it's a scanned or image-only PDF. Return a clear 422 ProblemDetail, or fall back to sending the PDF natively to Claude.

## 7. Testing

**Recommendation:** Use the Boot-managed JUnit Jupiter 6.1.3, AssertJ 3.27.7 and Mockito 5.24.0. Test the web layer with `@WebMvcTest` + `MockMvcTester`. Fake the AI at our own interface seam. Add at most one **WireMock 3.13.3 (standalone jar)** test for the real SDK wiring. Skip ArchUnit.

- Versions come from the Boot 4.2.1 BOM (section 2). JUnit 6.2.0-M1 and AssertJ 4.0.0-M1 are milestones, so don't use them.
- Web slice: `@WebMvcTest(AnalyzeController.class)` with `@MockitoBean BacklogPipeline`. `MockMvcTester` is the AssertJ-flavoured MockMvc, and `MockMvcTesterConfiguration` ships in `spring-boot-webmvc-test-4.2.1`. Test `multipart()` with a `MockMultipartFile`, the 400/413 ProblemDetail shape, and the happy path.
- Pipeline unit tests: a hand-written `FakeAiClient` that implements our `AiClient` interface. This is the same canned-response class as the offline mock mode (D-07), so it serves twice. These tests carry most of the value.
- **Faking the Anthropic HTTP API**, if we want one end-to-end test of SDK serialisation:
  - **WireMock**: stable is **3.13.3** (2026-12-15); 4.0.0 is still `beta.46`. Source: https://repo1.maven.org/maven2/org/wiremock/wiremock-standalone/maven-metadata.xml
    - Plain `org.wiremock:wiremock:3.13.3` depends on Jetty 11. Boot's BOM forces `jetty.version=12.1.16`, so that combination breaks.
    - Use **`org.wiremock:wiremock-standalone:3.13.3`**, which shades Jetty and has no conflicts. The alternative is `org.wiremock:wiremock-jetty12:3.13.3`, whose POM imports `jetty-bom 12.1.16`, exactly Boot's version.
    - Point the SDK's base URL at `wm.baseUrl()`.
  - **OkHttp MockWebServer**: `mockwebserver3:5.5.1` pulls `okhttp-jvm:5.5.1`, while `anthropic-java-client-okhttp:3.24.0` uses `okhttp:4.12.0`. Different artifactIds with the same `okhttp3.*` packages means duplicate classes on the test classpath (inferred from POMs, not run). **Avoid it**, or use the legacy `com.squareup.okhttp3:mockwebserver:4.12.0`, which pulls JUnit 4.
- ArchUnit 1.5.1 exists. Skip it: no value at ~500 LOC.

## 8. Frontend

**Recommendation:** Use **Vite 8.4.4 + React 19.3.1 + TypeScript (template pin `~7.0.2`; latest 7.1.2)**, scaffolded with `create-vite@9.4.1 --template react-ts`. Use plain CSS, `fetch` + `FormData`, and structured cards (no Markdown renderer). Test with Vitest 5.1.2 + RTL 16.3.3 + jsdom 31.3.0. Use **npm**. Lint with **oxlint** (the template default) and format with Prettier 3.10.3.

All versions come from `npm view <pkg> version` against registry.npmjs.org on 2026-12-18:

- Scaffold: `npm create vite@9.4.1 frontend -- --template react-ts`. The generated `package.json` has `react ^19.3.1`, `vite ^8.4.3`, `@vitejs/plugin-react ^6.3.1`, `typescript ~7.0.2`, `oxlint ^1.97.0` and `"build": "tsc -b && vite build"` (checked in the published template).
- **Linting changed.** create-vite now ships **oxlint** instead of ESLint. Also, `typescript-eslint@8.76.0` declares peer `typescript >=4.8.4 <6.1.0`, so it **does not support TS 7**. Keep oxlint 1.98.0 with the template's `.oxlintrc.json` (react, typescript and oxc plugins; `rules-of-hooks`). Don't add ESLint.
- Prettier 3.10.3 with a 3-line `.prettierrc` (`{"singleQuote": true, "semi": true, "printWidth": 100}`) is optional. oxfmt is still 0.83 (pre-1.0), so skip it.
- **UI kit.** None. A single `App.css` with CSS grid is enough for about 4 components: `UploadForm`, `ResultView` (summary, a story card list with priority/category badges and an acceptance-criteria checklist) and `ErrorBanner`. Add a "Download JSON / Markdown" button that builds a `Blob` and an object URL.
- **Markdown.** Render structured JSON as cards, which matches the schema-validated output better. The Markdown file is a *download*, generated server-side. `react-markdown 10.1.0` (last release 2025-03) is available if we ever need to render Markdown, but it isn't needed.
- **Upload:**

```ts
const fd = new FormData();
if (notesFile) fd.append('notes', notesFile); else fd.append('notesText', notesText);
if (backlogFile) fd.append('backlog', backlogFile);
const res = await fetch('/api/analyze', { method: 'POST', body: fd }); // don't set Content-Type; browser adds boundary
if (!res.ok) { const p = await res.json(); throw new Error(p.detail ?? p.title); } // RFC 9457 body
```

- **Dev proxy** (replaces CORS), in `vite.config.ts`: `server: { proxy: { '/api': 'http://localhost:8080' } }`.
- **Tests:** `vitest 5.1.2`, `@testing-library/react 16.3.3` (peer: React 18/19, `@testing-library/dom ^10`, latest 10.4.2), `@testing-library/user-event 14.6.15`, `@testing-library/jest-dom 8.0.0` (peer `vitest >=5 <6`; import `@testing-library/jest-dom/vitest` in the setup file) and `jsdom 31.3.0`. Config: `test: { environment: 'jsdom', setupFiles: './src/setupTests.ts' }`. Write 2–3 tests: rendering results from a fixture, and showing a ProblemDetail error, with `fetch` stubbed via `vi.stubGlobal`.
- **npm over pnpm.** npm 11 ships with Node and is in the `node:24-alpine` image, so reviewers need no corepack step. Commit `package-lock.json` and use `npm ci` in Docker.

## 9. Serving and Docker

**Recommendation:** Use **(a) a single container**: Spring serves the built React app from `classpath:/static`, so there's one port (8080) and one image. Use a multi-stage Dockerfile at the repo root.

- `spring.web.resources.static-locations` defaults to `classpath:/META-INF/resources/, /resources/, /static/, /public/` (4.2.1 metadata), so `index.html` in `static/` is served at `/` with no code.
- The UI is a single page with no client router, so it needs no SPA fallback controller.
- Option (b), nginx plus two containers, adds a config file, CORS or proxying, and a second image. That's more to review and adds no benefit here.
- `frontend-maven-plugin 2.0.2` could make `./mvnw package` build the UI too. Skip it: Docker does the UI build. The native path runs `npm run dev` and `./mvnw spring-boot:run` side by side (proxy). Optionally add a `scripts/build-local.sh` that copies `frontend/dist` into `backend/src/main/resources/static/`, which is git-ignored.

```dockerfile
# syntax=docker/dockerfile:1
FROM node:24-alpine AS web
WORKDIR /web
COPY frontend/package.json frontend/package-lock.json ./
RUN npm ci
COPY frontend/ ./
RUN npm run build                                   # -> /web/dist

FROM maven:3.10.3-eclipse-temurin-25 AS api
WORKDIR /api
COPY backend/pom.xml ./
RUN --mount=type=cache,target=/root/.m2 mvn -q -B dependency:go-offline
COPY backend/src ./src
COPY --from=web /web/dist ./src/main/resources/static
RUN --mount=type=cache,target=/root/.m2 mvn -q -B -DskipTests package && cp target/*.jar /app.jar

FROM eclipse-temurin:25-jre
RUN useradd --system --uid 10001 app
USER app
COPY --from=api /app.jar /app/app.jar
EXPOSE 8080
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=75", "-jar", "/app/app.jar"]   # args pass through => CLI works via compose run
```

```yaml
# docker-compose.yml
services:
  app:
    build: .
    image: backlog-assistant:local
    ports: ["8080:8080"]
    environment:
      ANTHROPIC_API_KEY: ${ANTHROPIC_API_KEY:-}          # empty => mock mode (D-07)
      BACKLOG_AI_MODE: ${BACKLOG_AI_MODE:-auto}          # auto | live | mock
      ANTHROPIC_MODEL: ${ANTHROPIC_MODEL:-claude-opus-5-5}
      LOGGING_STRUCTURED_FORMAT_CONSOLE: ${LOG_FORMAT:-}  # set "ecs" for JSON logs
    volumes:
      - ./samples:/data                                 # for: docker compose run --rm app --input=/data/...
```

- Ship `.env.example` with `ANTHROPIC_API_KEY=` and `BACKLOG_AI_MODE=auto`. Compose reads `.env` automatically. Keep `.env` git-ignored.
- Add a `.dockerignore` covering `**/node_modules`, `**/target`, `**/dist`, `.env` and `.git`.
- Skip the compose healthcheck. UNVERIFIED: whether `curl`/`wget` exist in `eclipse-temurin:25-jre`, so a healthcheck there may silently fail.

## 10. Java formatting and lint

**Recommendation:** Use **Spotless Maven plugin 3.12.0 + palantir-java-format 2.103.0** (Spotless's own default palantir version as of 3.12.0). Run `spotless:apply` by hand and `spotless:check` in CI. No Checkstyle.

- Sources: https://repo1.maven.org/maven2/com/diffplug/spotless/spotless-maven-plugin/maven-metadata.xml (3.12.0, 2026-11-21). https://github.com/diffplug/spotless/blob/main/plugin-maven/CHANGES.md says 3.12.0 bumps "default palantir-java-format version 2.102.0 -> 2.103.0".
- Why palantir over google-java-format: 4-space indent and 120 columns read more naturally for Spring code. google-java-format just shipped **2.0.0** (2026-10-30) with a new layout engine that "reformats more existing code than a typical release" and a default-on `--cleanup`. That's churn we don't need. Source: https://github.com/google/google-java-format/releases
- UNVERIFIED: palantir 2.103.0 running cleanly on JDK 25. Spotless handles the javac `--add-exports`. If it fails, pin `eclipse-temurin-21` for the Spotless step only, or drop Spotless (it's a nicety).

```xml
<plugin>
  <groupId>com.diffplug.spotless</groupId><artifactId>spotless-maven-plugin</artifactId><version>3.12.0</version>
  <configuration><java><palantirJavaFormat><version>2.103.0</version></palantirJavaFormat>
    <removeUnusedImports/><importOrder/></java></configuration>
</plugin>
```

Don't bind `check` to `verify` by default. Reviewers running `docker compose up` shouldn't fail on formatting.

## 11. Repo layout and Java packages

**Recommendation:** Use a flat monorepo: `backend/` (Maven), `frontend/` (Vite), `samples/`, `docs/`, `scripts/`, with the Dockerfile and compose file at the root. Use one Java module, packaged by role.

```
/
├── README.md                 # setup (docker + native), mock mode, LOC count method (D-10)
├── Dockerfile  docker-compose.yml  .env.example  .dockerignore  .gitignore
├── backend/                  # pom.xml, mvnw, .mvn/, src/main/{java,resources}, src/test/...
├── frontend/                 # package.json, package-lock.json, vite.config.ts, src/
├── samples/                  # 2–3 scenarios: notes (.md/.pdf) + backlog.json + expected-output notes
├── docs/                     # BRIEF, research/, SDD, architecture diagram, prompt design, AI-usage log
└── scripts/                  # run-samples.sh (CLI over samples/), optional build-local.sh
```

```
dev.sattwik.backlog                 (root: BacklogAssistantApplication — main() picks web vs CLI)
├── api        AnalyzeController, ApiErrors (@RestControllerAdvice), RequestIdFilter
├── cli        CliRunner (@Profile("cli"))
├── pipeline   BacklogPipeline (orchestrates: input -> prompt -> AI -> validate -> render), MarkdownRenderer
├── ai         AiClient (interface), AnthropicAiClient, MockAiClient, PromptBuilder, prompts/*.txt in resources
├── input      DocumentReader (txt/md/pdf), BacklogParser (JSON -> BacklogItem)
├── model      records: BacklogItem, UserStory, AcceptanceCriterion, Priority, AnalysisResult, RequirementSummary
└── config     AppProperties (@ConfigurationProperties "backlog": ai-mode, model, max-input-chars)
```

The group id `dev.sattwik` is a placeholder. Choose it in the SDD. `api` and `cli` are thin adapters over `pipeline`, and that's the "same pipeline" claim in D-04, visible in the package graph.

---

## Version pin table

| Component | Version | Source |
|---|---|---|
| Java (LTS) | 25 (Temurin 25.0.5.1+2) | https://api.adoptium.net/v3/info/available_releases |
| Runtime image | `eclipse-temurin:25-jre` (noble) | https://hub.docker.com/_/eclipse-temurin (tags API) |
| Build image | `maven:3.10.3-eclipse-temurin-25` | https://hub.docker.com/_/maven (tags API) |
| Node image | `node:24-alpine` (24.24.0) | https://hub.docker.com/_/node, https://nodejs.org/dist/index.json |
| Spring Boot | 4.2.1 | https://repo1.maven.org/maven2/org/springframework/boot/spring-boot/maven-metadata.xml |
| Spring Framework (managed) | 7.1.1 | spring-boot-dependencies-4.2.1.pom |
| Jackson 3 / Jackson 2 (managed) | 3.1.9 / 2.21.9 | spring-boot-dependencies-4.2.1.pom |
| Tomcat (managed) | 11.0.30 | spring-boot-dependencies-4.2.1.pom |
| Maven | 3.10.3 | https://maven.apache.org/docs/history.html |
| Maven Wrapper | 3.3.4 (only-script) | https://repo1.maven.org/maven2/org/apache/maven/plugins/maven-wrapper-plugin/maven-metadata.xml |
| Apache PDFBox | 3.0.8 | https://repo1.maven.org/maven2/org/apache/pdfbox/pdfbox/maven-metadata.xml |
| picocli (not used) | 4.7.7 | https://repo1.maven.org/maven2/info/picocli/picocli/maven-metadata.xml |
| JUnit Jupiter (managed) | 6.1.3 | spring-boot-dependencies-4.2.1.pom |
| AssertJ (managed) | 3.27.7 | spring-boot-dependencies-4.2.1.pom |
| Mockito (managed) | 5.24.0 | spring-boot-dependencies-4.2.1.pom |
| WireMock (standalone) | 3.13.3 | https://repo1.maven.org/maven2/org/wiremock/wiremock-standalone/maven-metadata.xml |
| Spotless Maven plugin | 3.12.0 | https://repo1.maven.org/maven2/com/diffplug/spotless/spotless-maven-plugin/maven-metadata.xml |
| palantir-java-format | 2.103.0 | https://repo1.maven.org/maven2/com/palantir/javaformat/palantir-java-format/maven-metadata.xml |
| Vite | 8.4.4 | https://www.npmjs.com/package/vite (registry) |
| create-vite | 9.4.1 | https://www.npmjs.com/package/create-vite |
| @vitejs/plugin-react | 6.3.1 | https://www.npmjs.com/package/@vitejs/plugin-react |
| React / React DOM | 19.3.1 | https://www.npmjs.com/package/react |
| TypeScript | ~7.0.2 (template pin); latest 7.1.2 | https://www.npmjs.com/package/typescript |
| oxlint | 1.98.0 | https://www.npmjs.com/package/oxlint |
| Prettier | 3.10.3 | https://www.npmjs.com/package/prettier |
| Vitest | 5.1.2 | https://www.npmjs.com/package/vitest |
| @testing-library/react | 16.3.3 | https://www.npmjs.com/package/@testing-library/react |
| @testing-library/jest-dom | 8.0.0 | https://www.npmjs.com/package/@testing-library/jest-dom |
| @testing-library/user-event | 14.6.15 | https://www.npmjs.com/package/@testing-library/user-event |
| jsdom | 31.3.0 | https://www.npmjs.com/package/jsdom |

## Open flags for other research files

1. **SDK agent:** Boot's BOM bumps the SDK's Jackson 2 from 2.18.13 to 2.21.9, and Kotlin stdlib to 2.4.21. Check the SDK's Jackson compatibility check. If needed, override with `<jackson-2-bom.version>`.
2. **SDK agent:** The SDK's OkHttp is 4.12.0. Don't add OkHttp 5 artifacts (`mockwebserver3`) to the test classpath.
3. UNVERIFIED items: Jackson 3 unchecked exceptions; palantir-java-format on JDK 25; a healthcheck tool inside `eclipse-temurin:25-jre`; the Docker wrapper command in section 3B (not executed). Also no official blog post for Boot 4.2.1 was found; the artifacts are on Central and it's start.spring.io's default.

## Sources

- Maven Central metadata: https://repo1.maven.org/maven2/ (spring-boot, spring-boot-dependencies 4.2.1 POM, pdfbox, wiremock*, mockwebserver3, spotless-maven-plugin, palantir-java-format, google-java-format, maven-wrapper-plugin, picocli, spring-shell-starter, archunit, frontend-maven-plugin, anthropic-java-core 3.24.0 POM, anthropic-java-client-okhttp 3.24.0 POM)
- Spring Boot system requirements: https://docs.spring.io/spring-boot/system-requirements.html
- Spring Boot 4.0 migration guide: https://github.com/spring-projects/spring-boot/wiki/Spring-Boot-4.0-Migration-Guide
- Spring Boot logging (structured logging): https://docs.spring.io/spring-boot/reference/features/logging.html
- Spring Initializr metadata and generated project: https://start.spring.io
- Property defaults: `META-INF/spring-configuration-metadata.json` in spring-boot-servlet, -tomcat, -webmvc, -autoconfigure and spring-boot 4.2.1 jars (Maven Central)
- spring-webmvc 7.1.1 / spring-web 7.1.1 jars (ResponseEntityExceptionHandler, MaxUploadSizeExceededException)
- Maven release history: https://maven.apache.org/docs/history.html
- Gradle current: https://services.gradle.org/versions/current
- Adoptium API: https://api.adoptium.net/v3/info/available_releases
- Docker Hub tags API: https://hub.docker.com/v2/repositories/library/{eclipse-temurin,maven,node}/tags
- Node.js releases: https://nodejs.org/dist/index.json
- npm registry (`npm view`), plus the create-vite 9.4.1 published `template-react-ts`
- google-java-format releases: https://github.com/google/google-java-format/releases
- Spotless Maven changelog: https://github.com/diffplug/spotless/blob/main/plugin-maven/CHANGES.md
