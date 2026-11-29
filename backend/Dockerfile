# syntax=docker/dockerfile:1
#
# Relentless API image for Cloud Run (SPEC §8.3, §10).
#
# Built for fast cold starts, since the service scales to zero:
#   - the jar is extracted, which starts faster than a nested "fat" jar
#   - a training run records an AOT cache (Java 25, JEP 483/514/515): classes come
#     pre-loaded and pre-linked, which roughly halves start-up time
#   - Cloud Run's startup CPU boost does the rest (deploy.yml)

# ---- Build: compile and package the jar -------------------------------------------------
# Runs on the build machine's own architecture: the jar is the same everywhere, and this avoids
# emulating the Maven build when an Apple silicon runner builds the amd64 image for Cloud Run.
FROM --platform=$BUILDPLATFORM eclipse-temurin:25-jdk AS build
WORKDIR /workspace

# Dependencies first, so this layer is cached until pom.xml changes.
COPY .mvn/ .mvn/
COPY mvnw pom.xml ./
RUN --mount=type=cache,target=/root/.m2 ./mvnw -B -ntp -q dependency:go-offline

# Tests, formatting and SpotBugs run in CI before anything reaches main.
COPY src/ src/
RUN --mount=type=cache,target=/root/.m2 \
    ./mvnw -B -ntp -q package -DskipTests -Dspotless.check.skip=true -Dspotbugs.skip=true \
 && java -Djarmode=tools -jar target/relentless-api.jar extract --layers --destination /workspace/extracted

# ---- Runtime --------------------------------------------------------------------------------
FROM eclipse-temurin:25-jre
WORKDIR /app

# One layer per rate of change: dependencies rarely, the application on every commit.
COPY --from=build /workspace/extracted/dependencies/ ./
COPY --from=build /workspace/extracted/spring-boot-loader/ ./
COPY --from=build /workspace/extracted/snapshot-dependencies/ ./
COPY --from=build /workspace/extracted/application/ ./

# The same JVM flags at training and at run time, so the cache is accepted. SerialGC suits
# Cloud Run's single vCPU, and makes the choice of collector independent of the build machine.
ENV JAVA_OPTS="-XX:+UseSerialGC -XX:MaxRAMPercentage=75 -XX:+ExitOnOutOfMemoryError"

# Training run: start the app without a database (aot-training profile), stop as soon as the
# context is ready, and write the AOT cache. Skipped with AOT_TRAINING=false, when the image is
# built under emulation (self-hosted Apple silicon runners); start-up is then slower, nothing else.
ARG AOT_TRAINING=true
RUN if [ "$AOT_TRAINING" = true ]; then \
      java $JAVA_OPTS -XX:AOTCacheOutput=app.aot -Dspring.context.exit=onRefresh \
        -Dspring.profiles.active=aot-training -jar relentless-api.jar; \
    fi

RUN useradd --system --uid 10001 --no-create-home relentless
USER 10001

EXPOSE 8080
ENTRYPOINT ["sh", "-c", "if [ -f app.aot ]; then set -- -XX:AOTCache=app.aot -jar relentless-api.jar \"$@\"; else set -- -jar relentless-api.jar \"$@\"; fi; exec java $JAVA_OPTS \"$@\"", "--"]
