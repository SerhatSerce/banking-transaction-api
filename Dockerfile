# ---------- Stage 1: build the jar ----------
FROM maven:3.9-eclipse-temurin-17 AS build
WORKDIR /app

# Download dependencies first (cached as long as pom.xml does not change)
COPY pom.xml .
RUN mvn -B -q dependency:go-offline

# Build the application (tests run in CI, not here)
COPY src ./src
RUN mvn -B -q package -DskipTests

# ---------- Stage 2: run the jar ----------
FROM eclipse-temurin:17-jre
WORKDIR /app

# Do not run the application as root
RUN useradd --system --uid 1001 spring
COPY --from=build /app/target/*.jar app.jar
USER spring

EXPOSE 8080
# Keep the JVM inside small free-tier containers (e.g. 512 MB on Render)
ENV JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=75.0 -XX:+UseSerialGC -Xss512k"

ENTRYPOINT ["java", "-jar", "/app/app.jar"]
