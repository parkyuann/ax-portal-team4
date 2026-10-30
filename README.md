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

### 전체 실행 (Docker Compose)

```bash
cp .env.example .env        # POSTGRES_PASSWORD를 반드시 채운다
docker compose up -d --build
docker compose ps           # db, backend가 healthy인지 확인
curl http://localhost:8080/actuator/health   # {"status":"UP"}
```

- 로컬에서는 `compose.override.yaml`이 자동으로 합쳐져 `127.0.0.1`에 8080(백엔드), 5432(DB) 포트가 열립니다.
- 운영 장비에서는 포트를 열지 않도록 override 없이 실행합니다: `docker compose -f compose.yaml up -d --build`
- DB 파일은 `./data/postgres`에 저장됩니다. 컨테이너를 지워도 남습니다.

현재 Compose에는 `db`, `backend`만 있습니다. 프론트엔드, NLP, 접속 프록시는 이후 추가합니다.

## 환경변수

`.env.example`을 `.env`로 복사해서 사용합니다.

| 이름 | 설명 | 기본값 |
|---|---|---|
| `TZ` | 시간대 | `Asia/Seoul` |
| `BASE_PATH` | 앱이 붙는 경로 | (빈 값 = 루트) |
| `POSTGRES_DB` | DB 이름 | `portal` |
| `POSTGRES_USER` | DB 사용자 | `portal` |
| `POSTGRES_PASSWORD` | DB 비밀번호 (필수, 비어 있으면 기동 거부) | (비밀값, 각자 설정) |
| `DB_MEM_LIMIT` | DB 컨테이너 메모리 상한 | `1g` |
| `BACKEND_MEM_LIMIT` | 백엔드 컨테이너 메모리 상한 (JVM 힙은 이 값의 75%) | `1g` |
| `DB_PORT` | 로컬 개발용 DB 포트 (override 전용) | `5432` |
| `BACKEND_PORT` | 로컬 개발용 백엔드 포트 (override 전용) | `8080` |
| `AUTH_MODE` | 로그인 방식. `test`일 때만 시험용 로그인 활성 | `test` |
| `TEST_LOGIN_PASSWORD` | 시험용 로그인 공통 비밀번호 | (비밀값, 각자 설정) |
| `ALERT_WEBHOOK_URL` | 메신저 알림 웹훅 URL | (비밀값, 각자 설정) |
| `HOLIDAY_API_KEY` | 공공데이터포털 특일 정보 API 키 (Encoding 키) | (비밀값, 각자 설정) |

## 기여 규칙

[CONTRIBUTING.md](CONTRIBUTING.md)를 따릅니다.
