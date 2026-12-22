# syntax=docker/dockerfile:1
# Один Dockerfile на все сервисы: docker build --build-arg SERVICE=crm-service .

# ---- Сборка ----
FROM eclipse-temurin:25-jdk AS build
ARG SERVICE
WORKDIR /src
COPY .mvn/ .mvn/
COPY mvnw pom.xml ./
COPY crm-events/pom.xml crm-events/
COPY crm-service/pom.xml crm-service/
COPY notification-service/pom.xml notification-service/
COPY gateway/pom.xml gateway/
COPY chat-service/pom.xml chat-service/
COPY integration-service/pom.xml integration-service/
RUN --mount=type=cache,target=/root/.m2 ./mvnw -B -q -pl ${SERVICE} -am dependency:go-offline || true
COPY crm-events/src crm-events/src
COPY ${SERVICE}/src ${SERVICE}/src
RUN --mount=type=cache,target=/root/.m2 ./mvnw -B -q -pl ${SERVICE} -am package -DskipTests -DskipITs \
    && java -Djarmode=tools -jar ${SERVICE}/target/${SERVICE}-*.jar extract --layers --launcher --destination /layers

# ---- Запуск ----
FROM eclipse-temurin:25-jre
RUN groupadd --system app && useradd --system --gid app app
WORKDIR /app
# Слои от редко меняющихся к часто меняющимся: зависимости кэшируются между сборками
COPY --from=build /layers/dependencies/ ./
COPY --from=build /layers/spring-boot-loader/ ./
COPY --from=build /layers/snapshot-dependencies/ ./
COPY --from=build /layers/application/ ./
USER app
EXPOSE 8080
ENV JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=75 -XX:+ExitOnOutOfMemoryError"
ENTRYPOINT ["java", "org.springframework.boot.loader.launch.JarLauncher"]
