# syntax=docker/dockerfile:1
# Build a partir da raiz do repositorio: docker build -f services/ms-consolidado/Dockerfile .
FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /build
COPY pom.xml ./
COPY services ./services
RUN --mount=type=cache,target=/root/.m2 \
    mvn -B -pl services/ms-consolidado -am package -DskipTests

FROM eclipse-temurin:21-jre-alpine
RUN addgroup -S app && adduser -S app -G app
WORKDIR /app
COPY --from=build /build/services/ms-consolidado/target/ms-consolidado-*.jar app.jar
# Container nao roda como root: reduz o impacto de uma eventual execucao remota de codigo.
USER app
EXPOSE 8080
ENV JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=75 -XX:+UseG1GC -XX:+ExitOnOutOfMemoryError"
ENTRYPOINT ["java", "-jar", "/app/app.jar"]
