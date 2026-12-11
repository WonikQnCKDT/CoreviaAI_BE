FROM eclipse-temurin:17-jdk-jammy AS builder

WORKDIR /workspace
COPY . ./

RUN sed -i 's/\r$//' gradlew \
    && chmod +x gradlew \
    && ./gradlew clean bootJar --no-daemon -x test

FROM eclipse-temurin:17-jre-jammy

RUN groupadd --system app \
    && useradd --system --gid app --home-dir /app app \
    && mkdir -p /app/storage \
    && chown app:app /app/storage

WORKDIR /app
COPY --from=builder --chown=app:app /workspace/build/libs/*-SNAPSHOT.jar app.jar

USER app
ARG BE_PORT=8001
EXPOSE ${BE_PORT}

ENTRYPOINT ["java", "-jar", "/app/app.jar"]
