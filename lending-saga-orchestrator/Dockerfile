# syntax=docker/dockerfile:1

FROM eclipse-temurin:21-jdk AS build

WORKDIR /workspace

COPY .mvn/ .mvn/
COPY mvnw pom.xml ./

RUN chmod +x mvnw \
    && ./mvnw --batch-mode --no-transfer-progress \
       -DskipTests dependency:go-offline

COPY src/ src/

RUN ./mvnw --batch-mode --no-transfer-progress \
    clean package -DskipTests


FROM eclipse-temurin:21-jre AS runtime

WORKDIR /application

COPY --from=build \
    /workspace/target/lending-saga-orchestrator.jar \
    /application/application.jar

USER 10001

EXPOSE 8080

ENTRYPOINT ["java", "-jar", "/application/application.jar"]