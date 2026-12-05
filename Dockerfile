# The API image. Two stages: the JDK builds the jar with the Gradle wrapper, then only the jar goes into a
# smaller JRE image. Tests are skipped here because CI runs them on every pull request
FROM eclipse-temurin:25-jdk AS build
WORKDIR /src
COPY gradlew settings.gradle build.gradle ./
COPY gradle gradle
# Dependencies first, in their own layer, so changing the code does not download them again
RUN ./gradlew dependencies --no-daemon -q > /dev/null
COPY src src
RUN ./gradlew bootJar --no-daemon -q

FROM eclipse-temurin:25-jre
WORKDIR /app
# Never run the application as root inside the container
RUN useradd --system --uid 1001 ironvault
COPY --from=build /src/build/libs/*.jar app.jar
USER ironvault
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "app.jar"]
