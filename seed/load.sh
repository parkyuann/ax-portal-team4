#!/usr/bin/env bash
# 개발용 시드 적재: 문서 PDF를 백엔드 컨테이너의 업로드 폴더에 넣고 dev-seed.sql을 넣는다.
#
# 쓰는 법 (저장소 어디서든 실행 가능. Windows는 Git Bash에서 실행)
#   seed/load.sh
#
#   - db와 backend 컨테이너가 떠 있어야 한다 (backend가 한 번 떠서 스키마가 만들어진 뒤).
#   - 장비에 psql이 없어도 된다. DB 컨테이너 안의 psql을 docker compose exec로 쓴다.
#   - PDF는 backend 컨테이너 안에서 backend 사용자 권한으로 쓴다. 호스트 폴더 소유자가
#     10001로 바뀐 장비에서도 권한 오류가 나지 않는다. 경로는 컨테이너의 UPLOAD_DIR을 따른다.
#   - 비어 있는 DB에만 넣는다.
#
# 개발·시연 환경 전용이다. 운영 DB에는 쓰지 않는다.
set -euo pipefail

# Git Bash가 /app/... 같은 인자를 Windows 경로로 바꾸지 않게 한다
export MSYS_NO_PATHCONV=1

here="$(cd "$(dirname "$0")" && pwd)"
cd "$here/.."   # compose.yaml이 있는 저장소 루트
compose=(docker compose -f compose.yaml)

# DB 컨테이너의 psql. 인자는 그대로 psql에 넘긴다 (SQL 파일은 표준 입력으로 준다)
psql_db() {
  "${compose[@]}" exec -T db sh -c 'psql -v ON_ERROR_STOP=1 -U "$POSTGRES_USER" -d "$POSTGRES_DB" "$@"' sh "$@"
}

if ! compose_ok="$("${compose[@]}" exec -T backend true 2>&1)"; then
  echo "중단: backend 컨테이너에 접속할 수 없습니다. db와 backend가 떠 있는지 확인하세요." >&2
  echo "${compose_ok}" >&2
  exit 1
fi

shopt -s nullglob
pdfs=("${here}"/documents/*.pdf)
if [ "${#pdfs[@]}" -eq 0 ]; then
  echo "중단: ${here}/documents/ 에 PDF가 없습니다." >&2
  exit 1
fi

# 이미 데이터가 있는 DB에는 넣지 않는다 (사업 코드 중복으로 어차피 실패하지만 이유를 먼저 알려 준다)
existing="$(psql_db -tA -c "SELECT count(*) FROM businesses" | tr -d '[:space:]')"
if [ "$existing" != "0" ]; then
  echo "중단: businesses 에 이미 ${existing}건이 있습니다. 비어 있는 DB에만 넣을 수 있습니다." >&2
  exit 1
fi

# 시드의 storage_path 와 같은 상대 경로(seed/<사업 코드>/<파일>)에 넣는다 (사업마다 따로 둔다)
for biz in BIZ1 BIZ2; do
  "${compose[@]}" exec -T backend sh -c 'mkdir -p "$UPLOAD_DIR/seed/$0"' "$biz"
  for pdf in "${pdfs[@]}"; do
    name="$(basename "$pdf")"
    "${compose[@]}" exec -T backend sh -c 'cat > "$UPLOAD_DIR/seed/$0/$1"' "$biz" "$name" < "$pdf"
  done
done
echo "PDF 복사 완료: backend 컨테이너의 \$UPLOAD_DIR/seed/{BIZ1,BIZ2}/"

psql_db < "${here}/dev-seed.sql"
echo "시드 적재 완료. 문서 색인은 스케줄러가 NLP에 요청한 뒤 index_status 가 READY 로 바뀝니다."
