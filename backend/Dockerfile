# syntax=docker/dockerfile:1
#
# Relentless API image for Cloud Run (SPEC §8.3, §10).
#
# Built for fast cold starts, since the service scales to zero:
#   - the jar is extracted, which starts faster than a nested "fat" jar
#   - a training run records an AOT cache (Java 25, JEP 483/514/515): classes come
#     pre-loaded and pre-linked, which roughly halves start-up time
#   - Cloud Run's startup CPU boost does the rest (deploy.yml)

# ---- Web app: the built web/ folder (SPEC §8.8, D36) ----------------------------------------
# deploy.yml builds web/ in its own job and passes the result as the "web" build context, which
# replaces this empty stage. A build without it, such as a local one, has no web page.
FROM scratch AS web

# ---- Build: compile and package the jar -------------------------------------------------
FROM eclipse-temurin:25-jdk AS build
WORKDIR /workspace

# Maven and the dependencies first, kept in this layer: it's cached until pom.xml changes, and a
# build then asks Maven Central for nothing. A cache mount wouldn't do that. A CI runner starts
# with an empty one, so every build would fetch Maven and every dependency again, and Maven
# Central refuses requests (HTTP 429) once an address, which runners share, has made too many.
COPY .mvn/ .mvn/
COPY mvnw pom.xml ./
# Tried again after a failure, up to six times over about five minutes. The wrapper's own download
# of Maven has no retry, so without this one refused request would fail the build and, on main,
# the deploy.
RUN attempt=1; pause=10; \
    until ./mvnw -B -ntp -q dependency:go-offline; do \
        if [ "$attempt" -ge 6 ]; then \
            echo "Maven or the dependencies couldn't be fetched in $attempt tries." >&2; exit 1; \
        fi; \
        echo "Fetching Maven or the dependencies failed (try $attempt of 6). Next try in $pause seconds." >&2; \
        sleep "$pause"; attempt=$((attempt + 1)); pause=$((pause * 2)); \
    done

# Tests, formatting and SpotBugs run in CI before anything reaches main.
COPY src/ src/
RUN ./mvnw -B -ntp -q package -DskipTests -Dspotless.check.skip=true -Dspotbugs.skip=true \
 && java -Djarmode=tools -jar target/relentless-api.jar extract --layers --destination /workspace/extracted

# ---- Runtime --------------------------------------------------------------------------------
FROM eclipse-temurin:25-jre
WORKDIR /app

# One layer per rate of change: dependencies rarely, the application on every commit.
COPY --from=build /workspace/extracted/dependencies/ ./
COPY --from=build /workspace/extracted/spring-boot-loader/ ./
COPY --from=build /workspace/extracted/snapshot-dependencies/ ./
# The body photo pose model (SPEC §4.17, models/NOTICE), read from models/ under /app.
COPY models/ models/
COPY --from=build /workspace/extracted/application/ ./

# The same JVM flags at training and at run time, so the cache is accepted. SerialGC suits
# Cloud Run's single vCPU, and makes the choice of collector independent of the build machine.
# ONNX Runtime (body photos) loads a native library, so JNI is enabled for it explicitly.
# The heap gets half the memory, not more: the AOT cache, the JVM's own memory and the pose model's
# native memory need about 350 MB besides, and with 75 % a batch of body photos pushed the 1 GiB
# instance over its limit (1 Dec 2026). Live data is about 100 MB. Fewer malloc arenas keep native
# memory from spreading across threads.
ENV JAVA_OPTS="-XX:+UseSerialGC -XX:MaxRAMPercentage=50 -XX:+ExitOnOutOfMemoryError --enable-native-access=ALL-UNNAMED"
ENV MALLOC_ARENA_MAX=2

# Training run: start the app without a database (aot-training profile), stop as soon as the
# context is ready, and write the AOT cache.
RUN java $JAVA_OPTS -XX:AOTCacheOutput=app.aot -Dspring.context.exit=onRefresh \
        -Dspring.profiles.active=aot-training -jar relentless-api.jar

# The web app after the training run, so a change to the page alone doesn't redo it. WebAppConfig
# serves it at / with an index.html fallback for the page's own addresses.
COPY --from=web / web/
ENV RELENTLESS_WEB_DIR=/app/web

RUN useradd --system --uid 10001 --no-create-home relentless
USER 10001

EXPOSE 8080
ENTRYPOINT ["sh", "-c", "exec java $JAVA_OPTS -XX:AOTCache=app.aot -jar relentless-api.jar \"$@\"", "--"]
