# Stage 1: Build and test with Maven on Eclipse Temurin JDK 25
FROM maven:3-eclipse-temurin-25 AS builder
WORKDIR /build
COPY pom.xml .
RUN mvn -B dependency:go-offline
COPY src ./src
RUN mvn -B clean package

# Stage 2: Minimal JRE 25 runtime container
FROM eclipse-temurin:25-jre-alpine
RUN addgroup -S aegis && adduser -S aegis -G aegis
WORKDIR /app

COPY --from=builder /build/target/aegisj-*.jar /app/aegisj.jar
COPY config/aegis.docker.properties /app/config/aegis.docker.properties

USER aegis
EXPOSE 8080 9090

ENTRYPOINT ["java", "-cp", "/app/aegisj.jar", "io.aegisj.AegisMain", "/app/config/aegis.docker.properties"]