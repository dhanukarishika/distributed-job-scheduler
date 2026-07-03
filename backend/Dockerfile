# --- Build stage ---
FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /app
COPY pom.xml .
RUN mvn dependency:go-offline -B
COPY src ./src
RUN mvn clean package -DskipTests -B

# --- Runtime stage ---
FROM eclipse-temurin:21-jre-alpine
WORKDIR /app
RUN addgroup -S scheduler && adduser -S scheduler -G scheduler
COPY --from=build /app/target/*.jar app.jar
USER scheduler
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "app.jar"]
