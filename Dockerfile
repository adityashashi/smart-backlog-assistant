# syntax=docker/dockerfile:1
# Multi-stage build (D-21): node builds the UI -> maven packages the jar with the UI inside -> slim JRE runs it.

# ---- 1. Frontend: Vite build -> /web/dist -----------------------------------
FROM node:24-alpine AS web
WORKDIR /web
COPY frontend/package.json frontend/package-lock.json ./
RUN npm ci --no-audit --no-fund
COPY frontend/ ./
RUN npm run build

# ---- 2. Backend: Maven package; the UI is served from classpath:/static (D-18) --
FROM maven:3.10.3-eclipse-temurin-25 AS api
WORKDIR /api
COPY backend/pom.xml ./
RUN --mount=type=cache,target=/root/.m2 mvn -B -q dependency:go-offline
COPY backend/src ./src
COPY --from=web /web/dist ./src/main/resources/static
RUN --mount=type=cache,target=/root/.m2 mvn -B -q -DskipTests package \
 && cp target/smart-backlog-assistant-*.jar /app.jar

# ---- 3. Runtime: JRE only, non-root ------------------------------------------
FROM eclipse-temurin:25-jre
RUN groupadd --system --gid 10001 app \
 && useradd --system --uid 10001 --gid app --no-create-home app \
 && mkdir -p /app/out && chown app:app /app/out
WORKDIR /app
COPY --from=api --chown=app:app /app.jar /app/app.jar
# Samples are baked in (SDD §15.1) so the UI's sample picker, mock fixtures and --eval work with no mounts.
COPY samples/ /app/samples/
ENV APP_SAMPLES_DIR=/app/samples
USER app
EXPOSE 8080
# Arguments pass through, so the CLI works too (relative paths resolve under /app; compose mounts ./out):
#   docker compose run --rm app --input=samples/inputs/... --backlog=samples/backlogs/... --out=out/sample-1
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=75", "-jar", "/app/app.jar"]
