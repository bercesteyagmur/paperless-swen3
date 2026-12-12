FROM maven:3.9.16-eclipse-temurin-25 AS build
WORKDIR /app
COPY pom.xml .
COPY src ./src
RUN mvn package -DskipTests

FROM eclipse-temurin:25-jre
WORKDIR /app
RUN mkdir -p /batch/inbox /batch/archive
COPY --from=build /app/target/batch-worker-0.0.1-SNAPSHOT.jar batch-worker.jar
ENTRYPOINT ["java", "-jar", "batch-worker.jar"]