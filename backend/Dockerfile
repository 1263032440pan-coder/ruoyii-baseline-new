# Base image
FROM openjdk:17-ea

# Timezone
ENV TZ=Asia/Shanghai
RUN ln -snf /usr/share/zoneinfo/$TZ /etc/localtime && echo $TZ > /etc/timezone

ENV APP_NAME=请填写项目名称 \
    APP_BASE_DIR=/home/workproject/java \
    SERVER_PORT=8080 \
    SPRING_PROFILES_ACTIVE=prod \
    LOG_PATH=/data/logs \
    JAR_FILE=/app.jar

# Application jar
COPY admin/target/admin.jar /app.jar

EXPOSE 8080

VOLUME ["/data/logs"]

# Create runtime directories from env vars, then start Spring Boot.
ENTRYPOINT ["sh", "-c", "mkdir -p \"$APP_BASE_DIR/uploadPath/$APP_NAME\" \"$LOG_PATH/$APP_NAME\" && exec java $JAVA_OPTS -Dspring.profiles.active=\"$SPRING_PROFILES_ACTIVE\" -Dserver.port=\"$SERVER_PORT\" -jar \"$JAR_FILE\""]
