#!/usr/bin/env bash
# 매일 백업: DB 덤프와 업로드 파일 스냅숏을 backups/에 만들고, 보관 기간이 지난 것을 지우고, 암호화해 장비 밖 폴더로 복사한다.
# 사용: infra/backup/backup.sh   (저장소 어디서 실행해도 된다. 자동 실행은 docs/DEPLOY.md 4.3절)
# 설정(.env 또는 환경변수, 환경변수가 우선):
#   BACKUP_KEEP_DAYS(기본 14), BACKUP_COPY_UPLOAD_KEEP_DAYS(장비 밖 업로드 보관 일수, 기본은 BACKUP_KEEP_DAYS와 같음),
#   BACKUP_COPY_DIR(비우면 장비 밖 복사 생략),
#   BACKUP_AGE_RECIPIENT(장비 밖 복사 암호화용 age 공개키, BACKUP_COPY_DIR을 쓰면 필수), BACKUP_KEEP_MONTHS(기본 0 = 월 보관 안 함)
set -euo pipefail

cd "$(dirname "$0")/../.."   # 저장소 루트. compose.yaml, .env, data/, backups/가 모두 여기 기준이다

log() { echo "[$(date '+%Y-%m-%d %H:%M:%S')] $*"; }
fail() { log "오류: $*" >&2; exit 1; }
# .env는 셸 문법이 아니라서 source하지 않고 필요한 키만 읽는다 (값에 공백·특수문자가 있어도 실행되지 않게)
env_get() { { grep -E "^$1=" .env 2>/dev/null || true; } | tail -n 1 | cut -d= -f2- | sed -e 's/^"//' -e 's/"$//'; }
dc() { docker compose -f compose.yaml "$@"; }
. infra/ops/notify.sh   # notify: 메신저 전송 (daily.sh와 같이 쓴다)

# 끝날 때 임시 파일과 잠금을 정리하고, 실패로 끝났으면 메신저로 알린다(운영 측 승인 2026-11-19, 마감 알림과 같은 채널).
# 설정 오류·잠금 남음처럼 백업을 시작하기 전에 실패해도 알리도록 맨 앞에서 등록한다
TMP_DUMP=""; TMP_SNAP=""; COPY_PART=""; LOCKED=""
on_exit() {
  local rc=$?
  [ -z "$TMP_DUMP" ] || rm -f "$TMP_DUMP"
  [ -z "$TMP_SNAP" ] || rm -rf "$TMP_SNAP"
  [ -z "$COPY_PART" ] || rm -f "$COPY_PART"   # 장비 밖에 쓰다 끊긴 파일
  [ -z "$LOCKED" ] || rmdir backups/.lock
  # 문구는 고정 문자열과 숫자만 쓴다(notify.sh). 자세한 사유는 로그에 있다. 알림이 실패해도 백업의 종료 코드는 그대로 둔다
  [ "$rc" -eq 0 ] || notify "[백업 실패] 매일 백업이 실패했습니다(종료 코드 $rc). 자동 실행(launchd)이면 backups/backup.log, 직접 실행했으면 화면 출력의 오류 줄과 배포 가이드 4.3절을 확인하세요." || true
}
trap on_exit EXIT

KEEP_DAYS="${BACKUP_KEEP_DAYS:-$(env_get BACKUP_KEEP_DAYS)}"
KEEP_DAYS="${KEEP_DAYS:-14}"
# 장비 밖 업로드는 날마다 전체를 올려 용량이 크므로 DB와 따로 줄일 수 있게 한다 (운영 측 결정 2026-11-19: DB 14일, 업로드 7일)
COPY_UPLOAD_KEEP_DAYS="${BACKUP_COPY_UPLOAD_KEEP_DAYS:-$(env_get BACKUP_COPY_UPLOAD_KEEP_DAYS)}"
COPY_UPLOAD_KEEP_DAYS="${COPY_UPLOAD_KEEP_DAYS:-$KEEP_DAYS}"
KEEP_MONTHS="${BACKUP_KEEP_MONTHS:-$(env_get BACKUP_KEEP_MONTHS)}"
KEEP_MONTHS="${KEEP_MONTHS:-0}"
COPY_DIR="${BACKUP_COPY_DIR:-$(env_get BACKUP_COPY_DIR)}"
RECIPIENT="${BACKUP_AGE_RECIPIENT:-$(env_get BACKUP_AGE_RECIPIENT)}"
[[ "$KEEP_DAYS" =~ ^[1-9][0-9]*$ ]] || fail "BACKUP_KEEP_DAYS는 1 이상의 정수여야 합니다: '$KEEP_DAYS'"
[[ "$COPY_UPLOAD_KEEP_DAYS" =~ ^[1-9][0-9]*$ ]] || fail "BACKUP_COPY_UPLOAD_KEEP_DAYS는 1 이상의 정수여야 합니다: '$COPY_UPLOAD_KEEP_DAYS'"
[[ "$KEEP_MONTHS" =~ ^[0-9]+$ ]] || fail "BACKUP_KEEP_MONTHS는 0 이상의 정수여야 합니다: '$KEEP_MONTHS'"

mkdir -p backups/db backups/uploads
# 백업과 복구가 동시에 돌지 않게 한다. 비정상 종료로 남았다면 다른 백업·복구가 없는 것을 확인하고 지운다
mkdir backups/.lock 2>/dev/null || fail "backups/.lock이 있습니다. 다른 백업·복구가 실행 중인지 확인하세요"
LOCKED=1
TS="$(date +%Y%m%d-%H%M%S)"
TMP_DUMP="backups/db/.portal-$TS.dump.part"   # 점(.)으로 시작해 완성본 목록·정리 대상에 섞이지 않는다
TMP_SNAP="backups/uploads/.part-$TS"

log "백업 시작 (보관 ${KEEP_DAYS}일)"

# 1) DB: 임시 파일에 받고, 읽히는지 확인한 뒤에만 완성본 이름으로 바꾼다 (반쪽 덤프가 백업으로 남지 않게)
dc exec -T db sh -c 'pg_dump -U "$POSTGRES_USER" -d "$POSTGRES_DB" -Fc' > "$TMP_DUMP"
dc exec -T db pg_restore --list < "$TMP_DUMP" > /dev/null || fail "덤프를 읽을 수 없습니다"
DUMP="backups/db/portal-$TS.dump"
mv "$TMP_DUMP" "$DUMP"
log "DB 덤프: $DUMP ($(du -h "$DUMP" | cut -f1))"

# 2) 업로드: 직전 스냅숏과 같은 파일은 하드링크로 만든다. 날마다 전체를 복사하지 않아 용량이 거의 늘지 않는다
SNAP=""
if [ -d data/uploads ]; then
  PREV="$(ls -1d backups/uploads/2* 2>/dev/null | tail -n 1 || true)"
  # --link-dest의 상대 경로는 받는 폴더 기준이다
  rsync -a ${PREV:+--link-dest="../$(basename "$PREV")"} data/uploads/ "$TMP_SNAP/"
  SNAP="backups/uploads/$TS"
  mv "$TMP_SNAP" "$SNAP"
  touch "$SNAP"   # rsync가 원본 폴더 시각을 복사하므로, 보관 기간 계산을 위해 백업 시각으로 맞춘다
  log "업로드 스냅숏: $SNAP"
else
  log "경고: data/uploads가 없어 업로드 백업을 건너뜁니다"
fi

# 3) 보관 기간 정리. 새 백업이 성공한 뒤에만 지우므로 백업이 며칠 실패해도 남은 백업이 모두 사라지지 않는다
find backups/db -maxdepth 1 -name 'portal-*.dump' -mtime +"$KEEP_DAYS" -print -exec rm -f {} +
find backups/uploads -mindepth 1 -maxdepth 1 -type d -name '2*' -mtime +"$KEEP_DAYS" -print -exec rm -rf {} +

# 4) 장비 밖 복사 (운영: 운영 관리자만 접근하는 Google 공유 드라이브의 동기화 폴더)
#    장비 밖 복사본은 age 공개키로 암호화한다. 복호화 키는 운영 측이 장비 밖에 보관하므로, 장비나 드라이브 폴더만으로는 열 수 없다.
#    장비 안 backups/는 원본 DB와 같은 디스크라 암호화하지 않는다(되돌리기에 장비 밖 키가 필요 없게, 4.2절).
if [ -z "$COPY_DIR" ]; then
  log "경고: BACKUP_COPY_DIR이 비어 있어 장비 밖 복사를 건너뜁니다. 장비가 고장 나면 이 백업도 함께 잃습니다"
else
  # 설정했는데 폴더가 없으면 Drive 연결이 끊긴 것이다. 조용히 넘어가지 않고 실패로 남긴다
  [ -d "$COPY_DIR" ] || fail "BACKUP_COPY_DIR 폴더가 없습니다: $COPY_DIR (Google Drive 연결 확인)"
  # 공개키를 빠뜨려 사용자 정보가 평문으로 장비 밖에 올라가지 않게, 키가 없으면 복사하지 않고 실패로 남긴다
  [ -n "$RECIPIENT" ] || fail "BACKUP_COPY_DIR을 쓰려면 BACKUP_AGE_RECIPIENT(age 공개키)를 설정해야 합니다 (docs/DEPLOY.md 4.3절)"
  command -v age > /dev/null || fail "age가 없습니다. Mac: brew install age / Ubuntu: sudo apt install age"
  mkdir -p "$COPY_DIR/db" "$COPY_DIR/uploads"

  # 임시 이름(.part)으로 끝까지 쓴 뒤에만 완성본 이름으로 바꾼다 (끊겨도 반쪽 파일이 완성본처럼 남지 않게)
  OUT_DUMP="$COPY_DIR/db/portal-$TS.dump.age"
  COPY_PART="$OUT_DUMP.part"
  age -r "$RECIPIENT" -o "$COPY_PART" "$DUMP"
  mv "$COPY_PART" "$OUT_DUMP"

  # 업로드는 그날 스냅숏 전체를 tar 하나로 묶어 암호화한다. 장비 밖에도 보관 기간이 적용되어, 지운 파일은 보관 기간 뒤 사라진다
  # ponytail: 날마다 전체를 올리므로 장비 밖 용량은 업로드 전체 크기 x 업로드 보관 일수. 업로드가 수십 GB로 커지면 증분 방식(restic 등)으로 바꾼다
  OUT_UP=""
  if [ -n "$SNAP" ]; then
    OUT_UP="$COPY_DIR/uploads/uploads-$TS.tar.age"
    COPY_PART="$OUT_UP.part"
    tar -C "$SNAP" -cf - . | age -r "$RECIPIENT" -o "$COPY_PART"
    mv "$COPY_PART" "$OUT_UP"
  fi
  COPY_PART=""
  find "$COPY_DIR/db" -maxdepth 1 -type f -name '*.age' -mtime +"$KEEP_DAYS" -print -exec rm -f {} +
  find "$COPY_DIR/uploads" -maxdepth 1 -type f -name '*.age' -mtime +"$COPY_UPLOAD_KEEP_DAYS" -print -exec rm -f {} +
  log "장비 밖 복사(암호화): $OUT_DUMP ${OUT_UP}"

  # 월 보관(선택): 달마다 그달 첫 백업을 monthly/에 따로 두고 KEEP_MONTHS개월(한 달을 31일로 계산) 보관한다
  if [ "$KEEP_MONTHS" -gt 0 ]; then
    mkdir -p "$COPY_DIR/monthly"
    if ! ls "$COPY_DIR/monthly/portal-${TS:0:6}"* > /dev/null 2>&1; then
      cp "$OUT_DUMP" "$COPY_DIR/monthly/"
      [ -z "$OUT_UP" ] || cp "$OUT_UP" "$COPY_DIR/monthly/"
      log "월 보관: $COPY_DIR/monthly/portal-$TS.dump.age"
    fi
    find "$COPY_DIR/monthly" -maxdepth 1 -type f -name '*.age' -mtime +$((KEEP_MONTHS * 31)) -print -exec rm -f {} +
  fi
fi

log "백업 완료 (${SECONDS}초)"
