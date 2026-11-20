# 메신저 알림 공통 부분. infra/ops/daily.sh와 infra/backup/backup.sh가 source해서 쓴다.
# 부르기 전에 저장소 루트로 cd하고 log, env_get 함수를 정의해 두어야 한다 (두 스크립트 맨 위와 같은 정의).
# 설정(.env 또는 환경변수, 환경변수가 우선): ALERT_WEBHOOK_URL·ALERT_WEBHOOK_FORMAT(마감 알림과 같은 채널)
#
# notify "<문구>"  보냈거나 웹훅이 비어 있으면 0, 형식 오류·전송 실패면 1
#   문구는 JSON에 그대로 들어가므로 따옴표(")와 역슬래시(\)를 넣지 않는다. 호출하는 쪽은 고정 문구와 숫자만 쓴다
notify() {
  local text="$1" webhook format payload
  webhook="${ALERT_WEBHOOK_URL:-$(env_get ALERT_WEBHOOK_URL)}"
  format="${ALERT_WEBHOOK_FORMAT:-$(env_get ALERT_WEBHOOK_FORMAT)}"
  format="${format:-DISCORD}"
  if [ -z "$webhook" ]; then
    log "ALERT_WEBHOOK_URL이 비어 있어 메신저로 보내지 않았습니다"
    return 0
  fi
  case "$format" in
    SLACK) payload="{\"text\":\"$text\"}" ;;
    DISCORD) payload="{\"content\":\"$text\",\"allowed_mentions\":{\"parse\":[]}}" ;;   # 문구에 @everyone이 섞여도 멘션하지 않게
    *) log "오류: ALERT_WEBHOOK_FORMAT은 DISCORD 또는 SLACK이어야 합니다: '$format'"; return 1 ;;
  esac
  # 본문은 표준입력으로 넘긴다. 명령줄 인자로 넘기면 Windows Git Bash가 한글을 다른 인코딩으로 바꿔 보낸다.
  # 웹훅 주소(토큰 포함)를 로그에 남기지 않도록 curl 오류는 종료 코드만 적는다
  if printf '%s' "$payload" | curl -fsS -o /dev/null --max-time 10 -H 'Content-Type: application/json; charset=utf-8' \
       --data-binary @- "$webhook" 2>/dev/null; then
    log "메신저로 알림을 보냈습니다"
  else
    log "오류: 메신저 전송 실패(curl 종료 코드 $?)"
    return 1
  fi
}
