# syntax=docker/dockerfile:1

FROM eclipse-temurin:21-jdk AS build

WORKDIR /workspace

COPY .mvn/ .mvn/
COPY mvnw pom.xml ./

RUN chmod +x mvnw \
    && ./mvnw --batch-mode --no-transfer-progress \
       -DskipTests dependency:go-offline

COPY src/ src/
COPY bin/ bin/

RUN ./mvnw --batch-mode --no-transfer-progress \
    clean package -DskipTests


FROM eclipse-temurin:21-jre AS runtime

WORKDIR /application

COPY --from=build \
    /workspace/target/external-systems-simulator.jar \
    /application/application.jar

COPY --from=build \
    /workspace/bin \
    /application/bin

USER 10001

# REST and Rule Engine gRPC ports. EXPOSE documents ports; it does not publish them.
EXPOSE 8080 9092

ENTRYPOINT ["java", "-jar", "/application/application.jar"]