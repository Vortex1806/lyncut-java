# syntax=docker/dockerfile:1

# ---------------------------------------------------------------------------
# build — compile and package the fat jar.
# pom.xml is copied first so the dependency layer is reused until it changes.
# ---------------------------------------------------------------------------
FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /build
COPY pom.xml .
RUN --mount=type=cache,target=/root/.m2 mvn -B -q dependency:go-offline
COPY src ./src
RUN --mount=type=cache,target=/root/.m2 mvn -B -q -DskipTests package \
 && cp target/lyncut-*.jar /build/app.jar

# ---------------------------------------------------------------------------
# runtime — JRE only, non-root. One image, two roles: the API by default, or the
# analytics worker via SPRING_PROFILES_ACTIVE=worker (see compose.prod.yaml).
# `init: true` in compose provides the PID 1 signal handling tini used to.
# ---------------------------------------------------------------------------
FROM eclipse-temurin:21-jre
WORKDIR /app

RUN groupadd --system app && useradd --system --gid app --no-create-home app
COPY --from=build --chown=app:app /build/app.jar ./app.jar
USER app

# Size the heap from the container's memory limit rather than the host's.
ENV JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=70 -XX:+ExitOnOutOfMemoryError"

ENTRYPOINT ["java", "-jar", "/app/app.jar"]
