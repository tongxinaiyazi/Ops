# syntax=docker/dockerfile:1.7

FROM eclipse-temurin:21-jdk-jammy AS build
WORKDIR /workspace

COPY .mvn/ .mvn/
COPY mvnw pom.xml ./
RUN sed -i 's/\r$//' mvnw && chmod +x mvnw
RUN --mount=type=cache,target=/root/.m2 \
    ./mvnw -B -Dmaven.test.skip=true dependency:go-offline

COPY src/ src/
RUN --mount=type=cache,target=/root/.m2 \
    ./mvnw -B -Dmaven.test.skip=true package && \
    find target -maxdepth 1 -type f -name 'agentops-*.jar' ! -name '*.original' -exec cp '{}' /workspace/app.jar \;

FROM eclipse-temurin:21-jre-jammy
LABEL org.opencontainers.image.title="智维云 AgentOps Backend"
LABEL org.opencontainers.image.description="Spring Boot backend for the AgentOps service desk"

RUN apt-get update && \
    apt-get install --yes --no-install-recommends ca-certificates curl libgomp1 && \
    rm -rf /var/lib/apt/lists/* && \
    groupadd --system agentops && \
    useradd --system --gid agentops --create-home --home-dir /home/agentops agentops && \
    install -d -o agentops -g agentops /home/agentops/.agentops/models

WORKDIR /app
COPY --from=build --chown=agentops:agentops /workspace/app.jar /app/app.jar

USER agentops
EXPOSE 8080
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=75.0", "-Dfile.encoding=UTF-8", "-jar", "/app/app.jar"]
