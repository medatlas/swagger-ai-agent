# syntax=docker/dockerfile:1.7
# Sample downstream services (demo only). Build context: sample-services/commerce-demo/
FROM eclipse-temurin:21-jdk AS build
WORKDIR /workspace
COPY .mvn/ .mvn/
COPY mvnw pom.xml ./
RUN --mount=type=cache,target=/root/.m2 ./mvnw -q -B dependency:go-offline
COPY src/ src/
RUN --mount=type=cache,target=/root/.m2 ./mvnw -q -B package -DskipTests \
    && java -Djarmode=tools -jar target/commerce-demo-*.jar extract --destination /workspace/app

FROM eclipse-temurin:21-jre
RUN groupadd --system app && useradd --system --gid app --no-create-home app
WORKDIR /app
COPY --from=build --chown=app:app /workspace/app/ ./
USER app
EXPOSE 8081
ENTRYPOINT ["java", "-jar", "commerce-demo-0.1.0-SNAPSHOT.jar"]
