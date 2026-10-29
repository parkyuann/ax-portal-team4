# 교육 운영 업무관리 포털

과정을 등록하면 할 일과 마감일이 생기고, 담당자가 처리하면 리더가 확인하는 포털입니다.

## 폴더 구조

| 폴더 | 내용 |
|---|---|
| `backend/` | API 서버 |
| `frontend/` | 웹 |
| `nlp/` | 물어보기 분류·검색 모듈 |
| `infra/` | Compose, 프록시, 백업 스크립트 |
| `docs/` | 배포 가이드, 관리자 매뉴얼 |

## 실행

프론트엔드 로컬 실행은 [frontend/README.md](frontend/README.md)를 참고합니다.

TODO: Compose 구성 후 작성 (`docker compose up -d`)

## 환경변수

`.env.example`을 `.env`로 복사해서 사용합니다.

| 이름 | 설명 | 기본값 |
|---|---|---|
| `TZ` | 시간대 | `Asia/Seoul` |
| `BASE_PATH` | 앱이 붙는 경로 | (빈 값 = 루트) |
| `AUTH_MODE` | 로그인 방식. `test`일 때만 시험용 로그인 활성 | `test` |
| `TEST_LOGIN_PASSWORD` | 시험용 로그인 공통 비밀번호 | (비밀값, 각자 설정) |
| `ALERT_WEBHOOK_URL` | 메신저 알림 웹훅 URL | (비밀값, 각자 설정) |
| `HOLIDAY_API_KEY` | 공공데이터포털 특일 정보 API 키 (Encoding 키) | (비밀값, 각자 설정) |

## 기여 규칙

[CONTRIBUTING.md](CONTRIBUTING.md)를 따릅니다.
