#!/usr/bin/env bash
# 의존성 라이선스 목록(docs/LICENSES.md의 "세부 목록")을 다시 만든다. 명세 제출물: 의존성 라이선스 목록
#
#   infra/licenses/collect.sh > /tmp/licenses.tsv
#
# 실행에 들어가는 것만 모은다. 출력은 구분<TAB>이름<TAB>버전<TAB>라이선스 줄이고,
# docs/LICENSES.md의 표는 이 출력으로 고친다. 의존성을 바꾼 PR에서 다시 돌린다.
#   backend : Gradle runtimeClasspath(실행 jar에 들어가는 것). 라이선스는 Gradle 캐시의 POM
#   frontend: npm ci --omit=dev(화면 번들). 라이선스는 각 package.json
#   nlp     : 실행 이미지에 설치된 패키지. 이미지를 먼저 빌드해 둔다(docker compose build nlp)
# Docker만 있으면 된다. 소스 폴더는 바꾸지 않는다.
set -euo pipefail
export MSYS_NO_PATHCONV=1   # Windows Git Bash가 컨테이너 경로를 바꾸지 않게

ROOT="$(cd "$(dirname "$0")/../.." && pwd)"
if pwd -W >/dev/null 2>&1; then ROOT_MOUNT="$(cd "$ROOT" && pwd -W)"; else ROOT_MOUNT="$ROOT"; fi
TOOL="$ROOT_MOUNT/infra/licenses"
# compose가 만드는 이미지 이름은 <폴더 이름>-nlp다. 다른 이름이면 NLP_IMAGE로 넘긴다
NLP_IMAGE="${NLP_IMAGE:-$(basename "$ROOT")-nlp}"

docker image inspect "$NLP_IMAGE" >/dev/null 2>&1 || {
  echo "오류: NLP 이미지 $NLP_IMAGE 가 없습니다. 먼저 docker compose build nlp" >&2; exit 2; }

# backend: 의존성 트리를 받고, 같은 캐시 볼륨의 POM에서 라이선스를 읽는다
docker run --rm -v "$ROOT_MOUNT/backend:/src" -v /src/build -v /src/.gradle \
    -v portal-test-gradle:/root/.gradle -w /src eclipse-temurin:21-jdk \
    sh gradlew -q dependencies --configuration runtimeClasspath --no-daemon \
  | docker run --rm -i -v portal-test-gradle:/root/.gradle:ro -v "$TOOL:/tool:ro" \
    python:3.13-slim python -I /tool/pom_licenses.py \
  | sed 's/^/backend\t/'

# frontend: 실행 의존성만 임시 폴더에 설치해 읽는다(설치 스크립트는 돌리지 않음)
docker run --rm -v "$ROOT_MOUNT/frontend:/src:ro" -v "$TOOL:/tool:ro" -v portal-test-npm:/root/.npm \
    node:24-alpine sh -c 'cp /src/package.json /src/package-lock.json /tmp/ && cd /tmp \
      && npm ci --omit=dev --ignore-scripts --no-audit --no-fund >/dev/null && node /tool/npm_licenses.js node_modules' \
  | sed 's/^/frontend\t/'

# nlp: 실행 이미지 안의 파이썬으로 설치된 패키지를 읽는다
docker run --rm --entrypoint /opt/venv/bin/python -v "$TOOL:/tool:ro" "$NLP_IMAGE" -I /tool/pip_licenses.py \
  | sed 's/^/nlp\t/'
