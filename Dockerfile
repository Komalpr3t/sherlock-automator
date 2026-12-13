# Stage 1: Build with Maven
FROM maven:3.9.9-eclipse-temurin-21-alpine AS builder
WORKDIR /workspace
COPY pom.xml .
RUN mvn -B -q dependency:go-offline
COPY src ./src
RUN mvn -B package -DskipTests

# Stage 2: Minimal non-root JRE runtime
FROM eclipse-temurin:21-jre-alpine
LABEL org.opencontainers.image.title="sherlock-automator" \
      org.opencontainers.image.description="Java-based self-healing Kubernetes monitoring, diagnosis, and remediation agent"

RUN addgroup -S sherlock && adduser -S -G sherlock sherlock
WORKDIR /app

COPY --from=builder /workspace/target/sherlock-automator-*.jar /app/sherlock-automator.jar
RUN chown -R sherlock:sherlock /app

USER sherlock:sherlock
EXPOSE 8080

HEALTHCHECK --interval=30s --timeout=5s --start-period=25s --retries=3 \
  CMD wget -qO- http://localhost:8080/actuator/health || exit 1

ENTRYPOINT ["java", "-XX:+UseContainerSupport", "-XX:MaxRAMPercentage=75.0", "-jar", "/app/sherlock-automator.jar"]
