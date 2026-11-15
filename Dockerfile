# syntax=docker/dockerfile:1
# Dockerfile multi-stage parametre : docker build --build-arg MODULE=token-philosopher --build-arg PORT=8200 -t philo/token-philosopher .
FROM maven:3.9-eclipse-temurin-21 AS build
ARG MODULE
WORKDIR /src
COPY . .
RUN --mount=type=cache,target=/root/.m2 mvn -B -q -pl ${MODULE} -am package -DskipTests

FROM eclipse-temurin:21-jre AS runtime
ARG MODULE
ARG PORT=8080
RUN useradd --system --uid 10001 app
WORKDIR /app
COPY --from=build /src/${MODULE}/target/${MODULE}-1.0.0.jar app.jar
USER app
ENV JAVA_OPTS="-XX:MaxRAMPercentage=75"
ENV PORT=${PORT}
EXPOSE ${PORT}
ENTRYPOINT ["sh","-c","exec java $JAVA_OPTS -jar app.jar"]
