FROM eclipse-temurin:21-jdk AS build
WORKDIR /src
COPY . .
RUN --mount=type=cache,target=/root/.gradle,sharing=locked ./gradlew --no-daemon :analyze:jar

FROM eclipse-temurin:21-jre
WORKDIR /app
RUN mkdir /data && chown 10001:10001 /data
COPY --from=build /src/analyze/build/libs/analyze.jar app.jar
USER 10001:10001
ENV DATA_DIR=/data
ENTRYPOINT ["java", "-jar", "/app/app.jar"]
