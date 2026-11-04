# 운영 이미지. EC2에서 docker compose -f docker-compose.prod.yml up -d --build 로 빌드·실행
# 1) 빌드: JDK 21로 실행 가능한 jar 생성 (테스트는 CI에서 돌리므로 여기서는 생략)
FROM eclipse-temurin:21-jdk AS build
WORKDIR /workspace
COPY gradlew settings.gradle build.gradle ./
COPY gradle gradle
RUN chmod +x gradlew && ./gradlew --no-daemon dependencies > /dev/null
COPY src src
RUN ./gradlew --no-daemon bootJar

# 2) 실행: JRE 21만, root가 아닌 사용자로
FROM eclipse-temurin:21-jre
RUN useradd --system --uid 1001 app
WORKDIR /app
COPY --from=build /workspace/build/libs/*.jar app.jar
USER app
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "/app/app.jar"]
