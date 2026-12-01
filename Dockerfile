# Generic runtime image for any service module.
# Build jars first:  ./mvnw clean package -DskipTests
# Then:              docker compose up --build
FROM eclipse-temurin:25-jre
ARG MODULE
# unprivileged user: a compromised JVM is not root inside the container
RUN groupadd --system --gid 10001 app && useradd --system --uid 10001 --gid app --no-create-home app
WORKDIR /app
COPY --chown=app:app ${MODULE}/target/${MODULE}-*.jar app.jar
USER 10001:10001
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=75", "-jar", "/app/app.jar"]
