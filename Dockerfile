FROM images.veryai.cn/ops/ops-images/jdk-21.0.10-template:v1.0

WORKDIR /app

COPY build/app.jar app.jar

EXPOSE 8080

ENTRYPOINT ["java", "-XX:MaxRAMPercentage=75.0", "-XX:+ExitOnOutOfMemoryError", "-jar", "/app/app.jar"]