# Tests run in GitHub Actions before Render deploys, so the image build skips them.
FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /src
COPY pom.xml .
RUN mvn -B -q dependency:go-offline
COPY src src
RUN mvn -B -q clean package -DskipTests

FROM eclipse-temurin:21-jre
WORKDIR /app
RUN useradd --system --no-create-home forgeboard && install -d -o forgeboard -g forgeboard /app/data/uploads
COPY --from=build /src/target/forgeboard-*.jar app.jar
USER forgeboard
# Sized for a 512 MB server. Render sets PORT; the app falls back to 8080.
ENV JAVA_TOOL_OPTIONS="-Xms64m -Xmx224m -XX:MaxMetaspaceSize=160m -XX:ReservedCodeCacheSize=48m -Xss512k -XX:+UseSerialGC -XX:TieredStopAtLevel=1"
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "app.jar"]
