#!/usr/bin/env bash
# 주요 조회 API의 응답 시간을 잰다(명세 백엔드 추가 미션: 주요 API 응답 95%가 0.5초 이하).
# infra/perf/data.sh load 로 대용량 예시 데이터를 넣은 뒤 실행한다.
#
# 쓰는 법 (Git Bash, macOS, Linux)
#   infra/perf/load.sh                         # http://127.0.0.1:3000 (개발용 override 포트)
#   infra/perf/load.sh https://<호스트><BASE_PATH>
#   PERF_REQUESTS=200 PERF_CONCURRENCY=10 infra/perf/load.sh
#
# 화면과 같은 경로(frontend nginx → backend)로 부른다. 계정은 예시 시드의 데모 로그인 계정이다.
# 도구는 curl·awk·xargs만 쓴다. 새 프로그램을 깔지 않아도 운영 Mac에서 같은 명령으로 잴 수 있다.
set -euo pipefail

base="${1:-http://127.0.0.1:3000}"
api="${base%/}/api"
requests="${PERF_REQUESTS:-200}"
concurrency="${PERF_CONCURRENCY:-10}"
business="${PERF_BUSINESS_ID:-1}"
limit="0.5"   # 초. 명세 기준(95% 응답)

work="$(mktemp -d)"
trap 'rm -rf "$work"' EXIT

# 데모 로그인 후 세션 쿠키 파일을 만든다. 한글 이름은 인자 대신 표준 입력으로 보내 셸 인코딩 문제를 피한다
login() {
  local jar="$work/$1.cookie" token
  token="$(curl -fsS -c "$jar" -b "$jar" "$api/auth/config" | grep -o '"csrfToken":"[^"]*"' | cut -d'"' -f4)"
  printf '{"email":"%s@example.com","name":"%s"}' "$1" "$2" |
    curl -fsS -o /dev/null -c "$jar" -b "$jar" -H "X-CSRF-Token: $token" \
      -H 'Content-Type: application/json' --data-binary @- "$api/auth/login"
  echo "$jar"
}

assignee="$(login user01 '강가온')"
leader="$(login lead01 '엄하늘')"
admin="$(login admin01 '여도담')"

# 상세 조회 대상: 담당자 목록의 첫 할 일
# head -1은 첫 줄만 읽고 끝나 앞 명령이 SIGPIPE로 실패하고, pipefail 때문에 스크립트가 표 없이 끝난다(macOS 확인). sed는 끝까지 읽는다
task_id="$(curl -fsS -b "$assignee" "$api/tasks/my?businessId=$business&page=1&size=20" | grep -o '"id":"[0-9]*"' | sed -n '1{s/[^0-9]//g;p;}')"

# 이름|쿠키|경로
targets=(
  "내 할 일 목록|$assignee|/tasks/my?businessId=$business&page=1&size=20"
  "담당자 홈|$assignee|/home/assignee?businessId=$business"
  "할 일 상세|$assignee|/tasks/$task_id"
  "리더 홈|$leader|/home/leader?businessId=$business"
  "과정 목록(관리자)|$admin|/courses?businessId=$business&page=1&size=20"
)

printf '기준: %s, 요청 %s회, 동시 %s개, 95%% 응답 %s초 이하\n\n' "$api" "$requests" "$concurrency" "$limit"
printf '%-20s %6s %6s %8s %8s %8s  %s\n' "API" "요청" "실패" "평균" "95%" "최대" "판정"

failed=0
for target in "${targets[@]}"; do
  IFS='|' read -r name jar path <<< "$target"
  url="$api$path"
  # 처음 몇 번은 JVM 준비(JIT·연결 풀) 시간이라 재지 않는다
  for _ in 1 2 3 4 5; do curl -s -o /dev/null -b "$jar" "$url"; done
  out="$work/result.txt"
  seq "$requests" | xargs -P "$concurrency" -I{} \
    curl -s -o /dev/null -b "$jar" -w '%{http_code} %{time_total}\n' "$url" > "$out"
  # 상태 코드가 200이 아닌 요청은 실패로 세고, 시간은 모든 요청으로 잰다. 95%는 정렬 후 올림 위치의 값
  read -r count avg p95 max < <(awk '{ print $2 }' "$out" | sort -n | awk '
    { t[NR] = $1; s += $1 } END { i = int(NR * 0.95 + 0.999); if (i > NR) i = NR
      printf "%d %.3f %.3f %.3f\n", NR, s / NR, t[i], t[NR] }')
  errors="$(awk '$1 != 200' "$out" | wc -l | tr -d ' ')"
  verdict="통과"
  if [ "$errors" != "0" ] || awk -v p="$p95" -v l="$limit" 'BEGIN { exit !(p > l) }'; then
    verdict="미달"; failed=1
  fi
  printf '%-20s %6s %6s %7ss %7ss %7ss  %s\n' "$name" "$count" "$errors" "$avg" "$p95" "$max" "$verdict"
done

exit "$failed"
