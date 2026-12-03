FROM maven:3.9-eclipse-temurin-17 AS build

WORKDIR /workspace
COPY pom.xml .
COPY src ./src
RUN mvn -B -DskipTests package

FROM eclipse-temurin:17-jre-jammy

RUN apt-get update \
    && apt-get install -y --no-install-recommends nginx gettext-base bash \
    && rm -rf /var/lib/apt/lists/*

WORKDIR /app
COPY --from=build /workspace/target/chatz-backend-0.1.0-SNAPSHOT.jar /app/app.jar
COPY docker/nginx.conf.template /etc/nginx/templates/default.conf.template
COPY docker/start.sh /app/start.sh
RUN chmod +x /app/start.sh

ENV PORT=10000 \
    CHTZ_PORT=3001 \
    CHTZ_SOCKET_PORT=3002 \
    CHTZ_UPLOADS_DIR=/var/data/uploads

EXPOSE 10000
ENTRYPOINT ["/app/start.sh"]
