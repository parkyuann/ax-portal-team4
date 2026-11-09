# 빌드 단계와 실행 단계를 나눠 실행 이미지에는 JRE와 jar만 남긴다 (이미지 크기·공격 면적 축소)
# eclipse-temurin 21 noble 이미지는 linux/amd64, linux/arm64를 모두 지원한다 (운영 장비가 Apple Silicon)
FROM eclipse-temurin:21-jdk-noble AS build
WORKDIR /workspace

# 빌드 설정만 먼저 복사해 의존성을 내려받는다. 소스만 바뀌면 이 레이어는 캐시를 재사용한다
COPY gradlew settings.gradle build.gradle ./
COPY gradle gradle
# Windows에서 체크아웃하면 실행 권한이 빠질 수 있어 명시적으로 부여한다
RUN chmod +x gradlew && ./gradlew dependencies --no-daemon > /dev/null

COPY src src
# 테스트는 CI에서 DB와 함께 따로 돌린다. 이미지 빌드에서는 실행 jar만 만든다
RUN ./gradlew bootJar --no-daemon

# 단계 이름 runtime은 CI가 이 단계만 캐시 없이 빌드할 때 쓴다(#60)
FROM eclipse-temurin:21-jre-noble AS runtime
WORKDIR /app

# 베이스 이미지가 늦게 다시 빌드되는 동안 이미 나온 OS 보안 수정판을 반영한다(#43). JRE는 apt 밖에 있어 바뀌지 않는다
# 패키지 목록은 지워 이미지 크기를 늘리지 않는다
RUN apt-get update && apt-get upgrade -y --no-install-recommends && rm -rf /var/lib/apt/lists/*

# root가 아닌 전용 사용자로 실행한다 (컨테이너 탈출 시 피해 축소)
# UID를 고정해 장비의 업로드 폴더 소유자를 항상 같은 값으로 맞출 수 있게 한다
RUN groupadd --gid 10001 app && useradd --uid 10001 --gid app --shell /usr/sbin/nologin app
COPY --from=build --chown=app:app /workspace/build/libs/*.jar app.jar
USER app

EXPOSE 8080
# 고정 -Xmx 대신 컨테이너 메모리 제한(mem_limit)의 75%를 힙으로 쓴다. 메모리 값을 compose 한 곳에서만 조정하기 위해
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=75", "-jar", "app.jar"]
