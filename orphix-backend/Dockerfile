# ORPHIX backend.
#
# Built in two stages so the published image carries only a JRE and the shaded jar, not Maven
# and the whole dependency cache. The image needs no IPv4 of its own: it listens on the port
# the host assigns through PORT, and the host publishes it over HTTPS.

FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /build
# Dependencies first, so a change to the source does not re-download them on every build.
COPY pom.xml .
RUN mvn -q -B dependency:go-offline
COPY src ./src
RUN mvn -q -B -DskipTests package

FROM eclipse-temurin:21-jre
WORKDIR /app

# The database lives on a mounted volume, so it survives a redeploy. ORPHIX_DB points here.
RUN mkdir -p /var/lib/orphix
VOLUME /var/lib/orphix

COPY --from=build /build/target/orphix-backend-1.0.0.jar /app/orphix-backend.jar

# The host overrides this; it is only the default for a plain "docker run".
ENV PORT=8080
EXPOSE 8080/tcp
EXPOSE 8081/udp

# Secrets are never baked into the image: DISCORD_CLIENT_SECRET, ORPHIX_TOKEN_KEY and
# CURSEFORGE_API_KEY are set as environment variables on the host instead, which is also why
# .env is not copied in.
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=75", "-jar", "/app/orphix-backend.jar"]
