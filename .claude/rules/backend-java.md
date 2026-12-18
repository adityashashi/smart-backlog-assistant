---
paths:
  - "backend/**/*.java"
---

# Java code in the backend

Conventions live in `backend/CLAUDE.md`; these are the checks to run on every Java edit.

- **Package rules (SDD §3.3).** Before adding an import from another `com.smartbacklog` package, confirm the
  dependency is allowed. `model` imports nothing but `com.fasterxml.jackson.annotation`. `com.anthropic.*`
  appears only in `ai.LiveBacklogAiClient` and `config.AiConfig`.
- **Records follow the SDD.** Component names, order and types match SDD §4 exactly: order is the JSON schema
  order the model fills, and requirements-before-stories is what grounds the stories.
- **Errors.** Throw `AppException(ProblemType.X, detail)`. The detail states numbers, ids or line/column, never
  document text. Catch only what you can map to a slug.
- **Limits.** Check size limits before parsing or calling the model; throw `input-too-large` with the limit and
  the actual value. Never cut text to fit.
- **Logging.** One `event key=value` line per SDD §11.1 event, at its listed level. Values: ids, counts, sizes,
  durations, tokens, slugs, sanitized names, 8-hex SHA prefixes.
- **Why-comments.** A one-line comment at each decision a reviewer would question (a status code, a limit, an
  ordering, a seam that exists for tests).
- **Build.** Compile and test through `scripts/mvn.sh` only (no local JDK). The stop hook runs
  `spotless:apply compile`; run `scripts/mvn.sh -B test -Dtest=<Class>` yourself for fast feedback.
- **Spring Boot 4.** `tools.jackson.databind.json.JsonMapper`, `@MockitoBean`,
  `org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest`. Boot 3 names fail to compile.
