# syntax=docker/dockerfile:1
# One Dockerfile for every Spring service. docker-compose passes the module name:
#   build: { context: ./backend, args: { SERVICE: order-service } }

# ---- Stage 1: build the jar with the Maven wrapper (JDK image) ----
FROM eclipse-temurin:25-jdk AS build
WORKDIR /workspace
COPY . .
ARG SERVICE
# The cache mount keeps downloaded Maven dependencies between builds.
# "locked" makes parallel builds of several services wait for each other instead of corrupting it.
# Tests are run on the host with .\mvnw test (they need Docker for Testcontainers).
RUN --mount=type=cache,target=/root/.m2,sharing=locked \
    chmod +x mvnw && ./mvnw -B -q -pl ${SERVICE} -am package -DskipTests

# ---- Stage 2: small runtime image (JRE only) ----
FROM eclipse-temurin:25-jre
# curl is only used by the Docker healthcheck
RUN apt-get update && apt-get install -y --no-install-recommends curl && rm -rf /var/lib/apt/lists/*
RUN groupadd --system app && useradd --system --gid app app
WORKDIR /app
ARG SERVICE
COPY --from=build /workspace/${SERVICE}/target/${SERVICE}.jar app.jar
USER app
# The JVM may use at most half of the container memory limit for its heap
ENV JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=50"
ENTRYPOINT ["java", "-jar", "/app/app.jar"]
