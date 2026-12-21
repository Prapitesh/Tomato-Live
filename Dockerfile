FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /app
COPY pom.xml .
COPY src src
RUN mvn -B verify
FROM eclipse-temurin:21-jre
WORKDIR /app
RUN groupadd --system tomato && useradd --system --gid tomato tomato
COPY --from=build /app/target/tomato-live-1.0.jar app.jar
USER tomato
EXPOSE 8080
ENTRYPOINT ["java","-jar","app.jar"]
