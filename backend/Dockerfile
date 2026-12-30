# syntax=docker/dockerfile:1
FROM maven:3.9-eclipse-temurin-21 AS dependencies
WORKDIR /app
COPY pom.xml .
FROM dependencies AS test
COPY src src
CMD ["mvn","-B","-ntp","clean","verify"]
FROM test AS build
RUN --mount=type=cache,id=stockflow-maven,target=/root/.m2 mvn -B -ntp -Dmaven.test.skip=true package
FROM eclipse-temurin:21-jre-alpine
WORKDIR /app
COPY --from=build /app/target/stockflow-1.0.0.jar app.jar
USER 10001
ENTRYPOINT ["java","-XX:MaxRAMPercentage=65","-jar","app.jar"]
