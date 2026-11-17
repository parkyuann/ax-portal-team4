# 2026-11-17 | 프론트엔드 개발 기록

- 작업 브랜치: feat/front-common-layout-auth
- 관련: 공통 UI PR 리뷰, ASK01

## 1. 오늘 작업한 내용


## 인계 — 2026-11-17 공통 UI PR 리뷰 반영

- ResultView 및 result/onRetry prop·출처 URL 처리 제거. ASK01/02/03 실제 응답 UI는 API 연동 PR에서 재구현. 추천 질문·전용 아이콘5개 제거, 등록 Q&A/문서 안내로 대체. 미사용 onAiAssistant/roleName 제거. 제품명 LION TIME System 통일, 직접 주황색은 ds-primary 사용. PNG 가로128px 축소: face21710B/AI11567B.
- 사용자 확정: 입력300자 유지. ASK01 현재1000자 계약과 차이 있음. 서버300자 정책은 백엔드 협의 필요하며 임의 변경 없음.
- 새 테스트3개:300자 속성/미연결 안내, 실제 스킵링크대상, 전송handler 네트워크0건. 3/3·타입검사포함build통과. 직전 전체실행은 새테스트2개 시점(최종3번째는 별도통과). 브라우저최신수정 재검증 미수행.
- rebase/force push 미실행: 저장소 AI커밋생성금지 지침에 따라 사람이 수행. 리뷰 제안 git fetch origin → git rebase --onto origin/dev 5e88075 feat/front-common-layout-auth. 현재 리뷰수정 미커밋이므로 사람이 먼저 검토/커밋 후 이력정리. WorkspacePage roleAssignmentLabel 유지, daily 양쪽기록보존. push --force-with-lease는 원격상태확인후 사람실행.

## 2. 검증 결과
위 인계 참고.

## 3. 트러블슈팅
API UI 타입 불일치는 연결 전 코드 제거로 정리.

## 4. 결정 및 공유 사항
입력300자는 사용자확정. 서버계약협의 필요.

## 5. 다음 작업
사람 diff검토·커밋·rebase 및 충돌해소·원격반영.

## 6. AI 활용 내역
Codex 코드수정·테스트·기록 초안. 사람검토 전.

- 원격 ngrok API는401 Basic인증 응답 확인. Vite DEV_API_TARGET/BASIC_USERNAME/BASIC_PASSWORD 서버전용 프록시 설정 추가,쿠키Domain/Secure 로컬개발보정. .env.example/frontend README 갱신. 타입검사포함build통과,실제자격증명 미입력으로원격인증성공미검증. 사용자 로컬.env입력후 dev재시작필요.

- 로그인/승인 오류 Alert를 fixed 상단 오버레이로 변경해 본문 밀림 제거, 닫기 추가. 타입검사 포함 build 통과. 실제 브라우저 재현검수 미수행.

- 사용자 후속: 로그인 오류를 최상단 대신 로그인 버튼 아래로 이동. min-height64px 안내영역 확보, 닫기/접근성 안내 유지. 초기 연결실패·승인 화면은 기존 오버레이 유지. 타입검사포함build통과,브라우저미검증.

- 로그인 안내 여백 후속:64px예약영역 제거. 오류는 로그인 버튼 위 absolute표시로 변경,가입승인 안내 원래간격복구. 타입검사포함build통과,브라우저시각검수미수행.

- 로그인 오류 최종 사용자지정:버튼 하단 top-full 말풍선(꼬리/그림자/닫기)으로 이동,메일 입력칸 가림 방지 및 본문위치유지. 타입검사포함build통과,브라우저미검증.

- 재리뷰 후 사용자 결정 변경: AI 입력 제한300→1000자로 수정해 ASK01 계약에 맞춤. textarea/카운터/회귀테스트 갱신. 관련3/3·타입검사포함build통과. 기존300자확정·서버축소협의는 최신결정으로대체. API연동없음.

- 재리뷰1/2반영: .env.example에 DEV_API_TARGET(안전한localhost예시),DEV_API_BASIC_USERNAME/PASSWORD(빈값) 추가. PR작업내용/메모 삽입문구를 상위 docs/issues/common-layout-pr-review-notes.md에 보관. 실제 원격PR본문수정은 미수행. 실제비밀값읽기/기록없음.
