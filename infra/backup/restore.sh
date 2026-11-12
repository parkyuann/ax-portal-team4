#!/usr/bin/env bash
# 백업 복구: DB를 덤프 시점으로 되돌리고 업로드 파일을 스냅숏에서 복원한다.
# 운영 중인 장비와 빈 장비(새로 clone하고 .env만 채운 폴더) 모두 같은 명령이다. 절차는 docs/DEPLOY.md 4.2·4.4절.
# 사용: infra/backup/restore.sh [-y] [-k <복호화 키 파일>] <DB 덤프> [업로드 백업]
#   장비 안 백업: <backups/db/portal-시각.dump> [backups/uploads/시각]
#   장비 밖 백업(암호화): -k <키 파일> <portal-시각.dump.age> [uploads-시각.tar.age]
set -euo pipefail

log() { echo "[$(date '+%Y-%m-%d %H:%M:%S')] $*"; }
fail() { log "오류: $*" >&2; exit 1; }
usage() { echo "사용: $0 [-y] [-k <복호화 키 파일>] <DB 덤프> [업로드 스냅숏 폴더 또는 .tar.age]" >&2; exit 2; }
abs() { (cd "$(dirname "$1")" && echo "$(pwd)/$(basename "$1")"); }   # 저장소 루트로 옮기기 전에 경로를 고정한다

YES=""
KEY=""
while getopts yk: OPT; do
  case "$OPT" in y) YES=1 ;; k) KEY="$OPTARG" ;; *) usage ;; esac
done
shift $((OPTIND - 1))
[ $# -ge 1 ] && [ $# -le 2 ] || usage
[ -f "$1" ] || fail "덤프 파일이 없습니다: $1"
DUMP="$(abs "$1")"
SNAP=""
if [ -n "${2:-}" ]; then
  [ -e "$2" ] || fail "업로드 백업이 없습니다: $2"
  SNAP="$(abs "$2")"
fi
# 장비 밖 백업(.age)은 복호화 키가 있어야 한다. 서비스를 멈추기 전에 확인한다
if [[ "$DUMP" == *.age || "$SNAP" == *.age ]]; then
  [ -n "$KEY" ] || fail "암호화된 백업(.age)은 -k <복호화 키 파일>이 필요합니다"
  [ -f "$KEY" ] || fail "복호화 키 파일이 없습니다: $KEY"
  command -v age > /dev/null || fail "age가 없습니다. Mac: brew install age / Ubuntu: sudo apt install age"
  KEY="$(abs "$KEY")"
fi

cd "$(dirname "$0")/../.."   # 저장소 루트
dc() { docker compose -f compose.yaml "$@"; }

echo "DB를 아래 덤프 시점으로 되돌립니다. 덤프 이후에 들어온 데이터는 사라집니다."
echo "  덤프: $DUMP"
echo "  업로드: ${SNAP:-(복원 안 함)}"
if [ -z "$YES" ]; then
  read -r -p "계속하려면 yes를 입력하세요: " ANSWER
  [ "$ANSWER" = "yes" ] || fail "취소했습니다"
fi

mkdir -p backups
mkdir backups/.lock 2>/dev/null || fail "backups/.lock이 있습니다. 다른 백업·복구가 실행 중인지 확인하세요"
PLAIN="backups/.restore.dump"   # 복호화한 덤프. 끝나면(실패해도) 지운다
trap 'rm -f "$PLAIN"; rmdir backups/.lock' EXIT

# 0) 암호화된 덤프는 먼저 복호화한다. age는 잘리거나 바뀐 파일을 오류로 알린다. 키가 틀렸으면 서비스를 멈추기 전에 끝난다
if [[ "$DUMP" == *.age ]]; then
  age -d -i "$KEY" -o "$PLAIN" "$DUMP" || fail "복호화하지 못했습니다. 키 파일이 이 백업의 공개키와 짝인지 확인하세요"
  DUMP="$PLAIN"
fi

# 1) DB만 켜고, DB를 쓰는 서비스는 멈춘다. --no-recreate: 이미 있는 db 컨테이너를 다시 만들지 않는다
dc up -d --wait --no-recreate db
dc stop backend frontend

# 2) DB 복구. 한 트랜잭션이라 중간에 실패하면 복구 전 상태 그대로 남는다
log "DB 복구 시작"
dc exec -T db sh -c 'pg_restore --clean --if-exists --no-owner --single-transaction -U "$POSTGRES_USER" -d "$POSTGRES_DB"' < "$DUMP"
log "DB 복구 완료"

# 3) 업로드 파일 복원. 스냅숏에 있던 파일을 덮어쓴다(4.2절과 같이 백업 뒤에 새로 올린 파일은 남는다)
if [ -n "$SNAP" ]; then
  mkdir -p data/uploads
  if [[ "$SNAP" == *.age ]]; then
    age -d -i "$KEY" "$SNAP" | tar -xf - -C data/uploads   # 평문 tar를 디스크에 남기지 않고 바로 푼다
  else
    rsync -a "$SNAP/" data/uploads/
  fi
  log "업로드 복원 완료"
fi

# 4) 다시 띄우고 healthy까지 기다린다
dc up -d --wait
dc ps
log "복구 완료 (${SECONDS}초)"
