# Chess server for Ultimate Chess. Build the JAR first:
#
#   ./gradlew :server:serverJar
#   docker build -t ultimate-chess-server server
#   docker run -d --name chess -p 27960:27960 -v chess-data:/data ultimate-chess-server
#
# All settings are UCM_* environment variables, see docs/SERVER.md.
FROM eclipse-temurin:21-jre-alpine

RUN addgroup -S chess && adduser -S -G chess chess && mkdir /data && chown chess:chess /data
COPY build/libs/ultimate-chess-server-*.jar /app/server.jar

USER chess
ENV UCM_DATA=/data UCM_HEALTH_PORT=8080
VOLUME /data
EXPOSE 27960 8080
HEALTHCHECK --interval=30s --timeout=3s CMD wget -qO- http://127.0.0.1:8080/health || exit 1
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=75", "-jar", "/app/server.jar"]
