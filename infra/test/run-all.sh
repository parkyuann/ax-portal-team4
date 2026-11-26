#!/usr/bin/env bash
# 한 명령 전체 테스트 (인수 조건: "한 명령으로 전체 테스트 실행. 운영 측 공통 테스트 세트 포함")
#
#   infra/test/run-all.sh                 # 백엔드·프론트·NLP 전부
#   infra/test/run-all.sh backend nlp     # 고른 것만
#
# 장비에 JDK·Node·Python이 없어도 되도록 CI(.github/workflows)와 같은 버전의 컨테이너에서 돌린다.
# 필요한 것은 Docker뿐이다. 운영 측 공통 테스트 세트는 백엔드 테스트(CommonRuleSetTest)에 들어 있다.
#
# 개발 스택(docker compose)과 섞이지 않게 일회용 네트워크·DB를 따로 만들고 끝나면 지운다.
# 소스 폴더는 바꾸지 않는다. 빌드 산출물(build, node_modules, dist)은 컨테이너 안 임시 볼륨에만 쓴다.
# 의존성 캐시만 이름 있는 볼륨(portal-test-*)에 남겨 다음 실행을 빠르게 한다.
set -uo pipefail

# Windows Git Bash가 /src 같은 컨테이너 경로를 Windows 경로로 바꾸지 않게 한다
export MSYS_NO_PATHCONV=1

ROOT="$(cd "$(dirname "$0")/../.." && pwd)"
# Docker Desktop(Windows)은 C:/... 형식 경로를 받는다
if pwd -W >/dev/null 2>&1; then
  ROOT_MOUNT="$(cd "$ROOT" && pwd -W)"
else
  ROOT_MOUNT="$ROOT"
fi

PARTS=("$@")
[ ${#PARTS[@]} -eq 0 ] && PARTS=(backend frontend nlp)
for part in "${PARTS[@]}"; do
  case "$part" in
    backend|frontend|nlp) ;;
    *) echo "오류: 알 수 없는 대상 '$part' (backend, frontend, nlp 중에서 고릅니다)" >&2; exit 2 ;;
  esac
done

command -v docker >/dev/null || { echo "오류: docker가 없습니다" >&2; exit 2; }

RUN_ID="portal-test-$$"
NETWORK="$RUN_ID"
DB="$RUN_ID-db"

cleanup() {
  docker rm -f "$DB" >/dev/null 2>&1 || true
  docker network rm "$NETWORK" >/dev/null 2>&1 || true
}
trap cleanup EXIT

# macOS 기본 bash(3.2)에는 연관 배열이 없어 대상 순서와 같은 인덱스 배열에 결과를 담는다
RESULT=()

run_backend() {
  docker network create "$NETWORK" >/dev/null
  # CI와 같은 DB 이미지. 끝나면 지우는 DB라 비밀번호 없이 접속한다
  docker run -d --name "$DB" --network "$NETWORK" --network-alias db \
    -e POSTGRES_DB=portal_test -e POSTGRES_USER=portal -e POSTGRES_HOST_AUTH_METHOD=trust \
    pgvector/pgvector:pg17 >/dev/null || return 1
  for _ in $(seq 1 60); do
    docker exec "$DB" pg_isready -U portal -d portal_test >/dev/null 2>&1 && break
    sleep 1
  done
  # TZ는 운영과 같게(날짜 계산). build·.gradle은 임시 볼륨이라 소스 폴더에 root 소유 파일이 생기지 않는다
  docker run --rm --network "$NETWORK" -e TZ=Asia/Seoul -e DB_HOST=db \
    -v "$ROOT_MOUNT/backend:/src" -v /src/build -v /src/.gradle \
    -v portal-test-gradle:/root/.gradle -w /src \
    eclipse-temurin:21-jdk sh gradlew test --no-daemon
}

run_frontend() {
  # node_modules·dist를 임시 볼륨으로 덮어 장비의 node_modules(다른 OS용 바이너리)를 건드리지 않는다
  docker run --rm -v "$ROOT_MOUNT/frontend:/src" -v /src/node_modules -v /src/dist \
    -v portal-test-npm:/root/.npm -w /src \
    node:24-alpine sh -c "npm ci --no-audit --no-fund && npm test && npm run build"
}

run_nlp() {
  # CI와 같이 표준 라이브러리와 합성 자료만 쓴다(모델·PDF를 받지 않음)
  # 테스트가 tests/.tmp에 임시 파일을 쓰므로 소스는 읽기 전용으로 붙이고 컨테이너 안에 복사해 돌린다
  docker run --rm -e PYTHONDONTWRITEBYTECODE=1 -v "$ROOT_MOUNT/nlp:/src:ro" \
    python:3.13-slim sh -c "cp -r /src /work && cd /work && python -m unittest discover -s tests"
}

failed=0
for part in "${PARTS[@]}"; do
  echo
  echo "=== $part 테스트 ==="
  start=$(date +%s)
  if "run_$part"; then
    RESULT+=("통과 ($(( $(date +%s) - start ))초)")
  else
    RESULT+=("실패 ($(( $(date +%s) - start ))초)")
    failed=1
  fi
done

echo
echo "=== 결과 ==="
for i in "${!PARTS[@]}"; do
  printf '%-9s %s\n' "${PARTS[$i]}" "${RESULT[$i]}"
done
exit "$failed"
