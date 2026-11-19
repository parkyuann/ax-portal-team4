#!/usr/bin/env bash
# 매일 운영 관찰: 컨테이너 로그를 날짜별 파일로 보관하고(기본 14일), 디스크 사용량이 기준을 넘으면 메신저로 알린다.
# 사용: infra/ops/daily.sh   (저장소 어디서 실행해도 된다. 자동 실행은 docs/DEPLOY.md 4.5절)
# 설정(.env 또는 환경변수, 환경변수가 우선):
#   LOG_KEEP_DAYS(기본 14), DISK_WARN_PERCENT(기본 80),
#   ALERT_WEBHOOK_URL·ALERT_WEBHOOK_FORMAT(마감 알림과 같은 채널. 비우면 경고를 이 스크립트 로그에만 남긴다)
set -euo pipefail

cd "$(dirname "$0")/../.."   # 저장소 루트. compose.yaml, .env, logs/가 모두 여기 기준이다

log() { echo "[$(date '+%Y-%m-%d %H:%M:%S')] $*"; }
fail() { log "오류: $*" >&2; exit 1; }
# .env는 셸 문법이 아니라서 source하지 않고 필요한 키만 읽는다 (backup.sh와 같은 방식)
env_get() { { grep -E "^$1=" .env 2>/dev/null || true; } | tail -n 1 | cut -d= -f2- | sed -e 's/^"//' -e 's/"$//'; }
dc() { docker compose -f compose.yaml "$@"; }

KEEP_DAYS="${LOG_KEEP_DAYS:-$(env_get LOG_KEEP_DAYS)}"
KEEP_DAYS="${KEEP_DAYS:-14}"
WARN="${DISK_WARN_PERCENT:-$(env_get DISK_WARN_PERCENT)}"
WARN="${WARN:-80}"
WEBHOOK="${ALERT_WEBHOOK_URL:-$(env_get ALERT_WEBHOOK_URL)}"
FORMAT="${ALERT_WEBHOOK_FORMAT:-$(env_get ALERT_WEBHOOK_FORMAT)}"
FORMAT="${FORMAT:-DISCORD}"
[[ "$KEEP_DAYS" =~ ^[1-9][0-9]*$ ]] || fail "LOG_KEEP_DAYS는 1 이상의 정수여야 합니다: '$KEEP_DAYS'"
[[ "$WARN" =~ ^[1-9][0-9]?$ ]] || fail "DISK_WARN_PERCENT는 1~99 사이 정수여야 합니다: '$WARN'"
[[ "$FORMAT" =~ ^(DISCORD|SLACK)$ ]] || fail "ALERT_WEBHOOK_FORMAT은 DISCORD 또는 SLACK이어야 합니다: '$FORMAT'"

mkdir -p logs
mkdir logs/.lock 2>/dev/null || fail "logs/.lock이 있습니다. 다른 실행이 끝났는지 확인하고 지우세요"
trap 'rmdir logs/.lock' EXIT
errors=0

# ---------------------------------------------------------------
# 1) 로그 보관. 지난 실행 이후의 로그만 받는다.
#    시각은 Unix 초로 주고받는다. Mac(BSD)과 Linux(GNU)의 date 옵션이 달라도 date +%s는 같다.
#    장비가 하루 꺼져 있었어도 지난 실행 시각부터 이어 받으므로 빈 날이 생기지 않는다
#    (그 사이 로그가 json-file 상한을 넘어 밀려났다면 그만큼은 없다).
# ---------------------------------------------------------------
NOW="$(date +%s)"
SINCE="$(cat logs/.last-run 2>/dev/null || true)"
[[ "$SINCE" =~ ^[0-9]+$ ]] || SINCE=$((NOW - 86400))   # 첫 실행은 최근 하루
DAY_DIR="logs/$(date +%Y-%m-%d)"
mkdir -p "$DAY_DIR"

# compose 파일 조합(프록시 포함 여부)과 상관없이 이 프로젝트의 컨테이너를 모두 찾는다
# -a: db가 멈춘 날(장애)에도 로그를 받아야 하므로 정지된 컨테이너까지 찾는다
DB_ID="$(dc ps -a -q db || true)"
[ -n "$DB_ID" ] || fail "db 컨테이너를 찾지 못했습니다. 저장소 루트에서 포털을 띄운 적이 있는지 확인하세요"
PROJECT="$(docker inspect -f '{{index .Config.Labels "com.docker.compose.project"}}' "$DB_ID")"
while read -r id service; do
  [ -n "$id" ] || continue
  # 같은 날 두 번 돌면 이어 붙인다. gzip은 여러 덩어리를 이어 붙인 파일도 zcat으로 그대로 읽힌다
  if docker logs --timestamps --since "$SINCE" --until "$NOW" "$id" 2>&1 | gzip >> "$DAY_DIR/$service.log.gz"; then
    :
  else
    log "오류: $service 로그를 받지 못했습니다"; errors=$((errors + 1))
  fi
done < <(docker ps -a --filter "label=com.docker.compose.project=$PROJECT" \
           --format '{{.ID}} {{.Label "com.docker.compose.service"}}')
# 모두 받은 뒤에만 기록한다. 중간에 실패하면 다음 실행이 같은 구간부터 다시 받는다
[ "$errors" -gt 0 ] || echo "$NOW" > logs/.last-run
log "로그 보관: $DAY_DIR"

find logs -mindepth 1 -maxdepth 1 -type d -name '20*' -mtime +"$KEEP_DAYS" -print -exec rm -rf {} +

# ---------------------------------------------------------------
# 2) 디스크 경고. 두 곳을 본다.
#    장비(Mac) 디스크: data/(DB·업로드)와 backups/가 있는 곳
#    Colima VM 디스크: 이미지와 컨테이너 로그가 있는 곳. 컨테이너의 / 가 VM 디스크다
# ---------------------------------------------------------------
usage() { awk 'NR==2 { sub("%", "", $5); print $5 }'; }
HOST_USE="$(df -P . | usage)"
VM_USE="$(dc exec -T db sh -c 'df -P /' | usage || true)"   # sh -c로 넘긴다. Windows Git Bash가 / 인자를 경로로 바꾸는 것을 피한다
log "디스크 사용량: 장비 ${HOST_USE}% · Colima VM ${VM_USE:-?}% (기준 ${WARN}%)"

alerts=()
[ "${HOST_USE:-0}" -lt "$WARN" ] || alerts+=("장비 디스크 ${HOST_USE}%")
[ -z "$VM_USE" ] || [ "$VM_USE" -lt "$WARN" ] || alerts+=("Colima VM 디스크 ${VM_USE}%")
[ -n "$VM_USE" ] || { log "오류: Colima VM 디스크 사용량을 읽지 못했습니다 (db 컨테이너가 멈춰 있으면 읽을 수 없습니다)"; errors=$((errors + 1)); }

if [ "${#alerts[@]}" -gt 0 ]; then
  # 숫자와 고정 문구만 들어가 JSON 이스케이프가 필요 없다
  joined="${alerts[0]}"
  [ "${#alerts[@]}" -lt 2 ] || joined="$joined, ${alerts[1]}"
  text="[디스크 경고] $joined (기준 ${WARN}%). 배포 가이드 4.5절의 정리 방법을 확인하세요."
  log "$text"
  if [ -z "$WEBHOOK" ]; then
    log "ALERT_WEBHOOK_URL이 비어 있어 메신저로 보내지 않았습니다"
  else
    if [ "$FORMAT" = SLACK ]; then
      payload="{\"text\":\"$text\"}"
    else
      payload="{\"content\":\"$text\",\"allowed_mentions\":{\"parse\":[]}}"
    fi
    # 본문은 표준입력으로 넘긴다. 명령줄 인자로 넘기면 Windows Git Bash가 한글을 다른 인코딩으로 바꿔 보낸다.
    # 웹훅 주소(토큰 포함)를 로그에 남기지 않도록 curl 오류는 종료 코드만 적는다
    if printf '%s' "$payload" | curl -fsS -o /dev/null --max-time 10 -H 'Content-Type: application/json; charset=utf-8'          --data-binary @- "$WEBHOOK" 2>/dev/null; then
      log "메신저로 경고를 보냈습니다"
    else
      log "오류: 메신저 전송 실패(curl 종료 코드 $?)"; errors=$((errors + 1))
    fi
  fi
fi

[ "$errors" -eq 0 ] || fail "오류 ${errors}건"
log "완료"
