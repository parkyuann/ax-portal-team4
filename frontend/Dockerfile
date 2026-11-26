# 빌드 단계와 실행 단계를 나눠 실행 이미지에는 nginx와 정적 파일만 남긴다
# 두 베이스 이미지 모두 linux/amd64, linux/arm64를 지원한다 (운영 장비가 Apple Silicon)
FROM node:24-alpine AS build
WORKDIR /app

# 의존성 파일만 먼저 복사한다. 소스만 바뀌면 npm ci 레이어는 캐시를 재사용한다
COPY package.json package-lock.json .npmrc ./
RUN npm ci

COPY . .
# Vite가 경로를 번들에 고정하므로 빌드 시점에 받는다. vite.config.js가 이 환경 변수를 읽는다
ARG BASE_PATH=""
RUN npm run build

# 비root 사용자로 실행하고 8080 포트를 쓰는 nginx 공식 변형 이미지다
# slim은 curl이 없다. 쓰지 않는 패키지의 취약점으로 CI가 막히지 않게 하기 위해
# 단계 이름 runtime은 CI가 이 단계만 캐시 없이 빌드할 때 쓴다(#60)
# apk upgrade는 Alpine 패키지만 갱신하므로 Trivy가 nginx 취약점으로 실패하면 아래 이미지 태그를 수정판으로 올린다.
FROM nginx/nginx-unprivileged:1.30.7-alpine-slim AS runtime
# 베이스 이미지가 늦게 다시 빌드되는 동안 이미 나온 OS 보안 수정판을 반영한다(백엔드 #43과 같은 이유)
# 베이스 이미지는 nginx 사용자로 끝나므로 설치할 때만 root로 바꿨다가 되돌린다
USER root
RUN apk upgrade --no-cache
USER 101
ARG BASE_PATH=""
# 시작할 때 이미지 내장 envsubst가 templates의 BASE_PATH를 채워 conf.d에 설정을 만든다
COPY nginx.conf.template /etc/nginx/templates/default.conf.template
# 정적 파일을 앱 경로 아래에 둔다. URL과 폴더 구조가 같아 nginx 설정이 단순해진다
# nginx 기본 환영 페이지가 노출되지 않게 기본 폴더 대신 전용 폴더를 쓴다
COPY --from=build /app/dist /srv/portal${BASE_PATH}/
