#!/usr/bin/env bash
# 성능 측정용 대용량 예시 데이터(과정 300개, 할 일 약 2만 건)를 넣거나 지운다.
#
# 쓰는 법 (저장소 어디서든. Windows는 Git Bash)
#   infra/perf/data.sh load    # 넣기. seed/load.sh 로 예시 시드를 먼저 넣어 둔다
#   infra/perf/data.sh clear   # 'PERF-' 과정과 딸린 행만 지우기
#
# 측정 전용 환경에서만 쓴다. 시연·운영 DB에 넣으면 알림 묶음과 화면 목록에 이 데이터가 섞인다.
# 장비에 psql이 없어도 된다. DB 컨테이너 안의 psql을 쓴다(seed/load.sh 와 같은 방식).
set -euo pipefail
export MSYS_NO_PATHCONV=1   # Git Bash가 경로 인자를 Windows 경로로 바꾸지 않게 한다

here="$(cd "$(dirname "$0")" && pwd)"
cd "$here/../.."   # compose.yaml 이 있는 저장소 루트

case "${1:-}" in
  load) sql="$here/data.sql" ;;
  clear) sql="$here/data-clear.sql" ;;
  *) echo "쓰는 법: $0 load|clear" >&2; exit 2 ;;
esac

docker compose -f compose.yaml exec -T db \
  sh -c 'psql -v ON_ERROR_STOP=1 -U "$POSTGRES_USER" -d "$POSTGRES_DB"' < "$sql"
