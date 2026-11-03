# 교육 운영 업무관리 포털 'LION TIME'

Every task, right on time.
과정을 등록하면 할 일과 마감일이 생기고, 담당자가 처리하면 리더가 확인하는 포털입니다.

## 팀원

| 이름   | 역할       | GitHub             |
| ------ | ---------- | ------------------ |
| 신수빈 | PM / UI·UX | @sinsubin1016-blip |
| 박규나 | 프론트엔드 | @Gyu-me            |
| 박은진 | 백엔드     | @eunjin-dev        |
| 박유안 | NLP        | @parkyuann         |
| 배성민 | 클라우드   | @dkfals8835-rgb    |

## 폴더 구조

```text
ax-portal-team4/
├── .github/                   # 이슈·PR 템플릿
├── backend/                   # API 서버
├── frontend/                  # React 웹 프론트엔드
│   ├── src/
│   │   ├── App.jsx            # 메인 화면
│   │   ├── main.jsx           # 앱 진입점
│   │   └── styles.css         # 공통 스타일
│   ├── index.html
│   ├── package.json
│   └── vite.config.js         # Vite 설정
├── nlp/                       # 물어보기 분류·검색 모듈
├── infra/                     # 배포·인프라 구성
├── docs/
│   ├── API_SPEC.md            # API 명세서
│   ├── API_USAGE.md           # API 사용 가이드
│   ├── project-scope.md       # 팀 구현 범위
│   └── daily/                 # 일일 개발 기록 안내·양식
├── .env.example               # 환경변수 예시
├── CONTRIBUTING.md            # 기여 규칙
└── README.md
```

## 실행

프론트엔드 로컬 실행은 [frontend/README.md](frontend/README.md)를 참고합니다.

### 전체 실행 (Docker Compose)

```bash
cp .env.example .env        # POSTGRES_PASSWORD, AUTH_MODE를 반드시 채운다
docker compose up -d --build
docker compose ps           # db, backend, frontend가 healthy인지 확인
curl http://localhost:8080/actuator/health   # {"status":"UP"}
```

<<<<<<< Updated upstream
- 로컬에서는 `compose.override.yaml`이 자동으로 합쳐져 `127.0.0.1`에 8080(백엔드), 5432(DB) 포트가 열립니다.
- 운영 장비에서는 포트를 열지 않도록 override 없이 실행합니다: `docker compose -f compose.yaml up -d --build`
- DB 파일은 `./data/postgres`, 업로드 파일은 `./data/uploads`에 저장됩니다. 컨테이너를 지워도 남습니다.
- Linux에서는 첫 실행 전에 업로드 폴더 권한을 맞춥니다. 백엔드는 UID 10001로 실행됩니다: `mkdir -p data/uploads && sudo chown 10001:10001 data/uploads`
=======
웹 화면은 <http://localhost:3000>에서 엽니다.
>>>>>>> Stashed changes

- 로컬에서는 `compose.override.yaml`이 자동으로 합쳐져 `127.0.0.1`에 3000(웹), 8080(백엔드), 5432(DB) 포트가 열립니다.
- 운영 장비에서는 포트를 열지 않도록 override 없이 실행합니다: `docker compose -f compose.yaml up -d --build`
- DB 파일은 `./data/postgres`, 업로드 파일은 `./data/uploads`에 저장됩니다. 컨테이너를 지워도 남습니다.
- Linux에서는 첫 실행 전에 업로드 폴더 권한을 맞춥니다. 백엔드는 UID 10001로 실행됩니다: `mkdir -p data/uploads && sudo chown 10001:10001 data/uploads`

- `BASE_PATH`는 `/portal`처럼 `/`로 시작하고 끝에 `/`를 붙이지 않습니다. 프론트 번들에 고정되므로 값을 바꾸면 `docker compose up -d --build`로 다시 빌드합니다.
- `AUTH_MODE=demo`는 이메일과 이름만 확인하므로 계정 소유를 증명하지 않습니다. 운영에서는 끕니다.

현재 Compose에는 `db`, `backend`, `frontend`가 있습니다. NLP와 접속 프록시는 이후 추가합니다.

## 환경변수

`.env.example`을 `.env`로 복사해서 사용합니다.

| 이름                  | 필수 | 설명                                          | 기본값              |
| --------------------- | ---- | --------------------------------------------- | ------------------- |
| `POSTGRES_PASSWORD`   | 예   | DB 비밀번호. 비어 있으면 기동 거부            | (비밀값, 각자 설정) |
<<<<<<< Updated upstream
| `AUTH_MODE`           | 예   | 로그인 방식. `test`일 때만 시험용 로그인 활성 | 없음                |
=======
| `AUTH_MODE`           | 예   | 로그인 방식. `demo`일 때만 데모 로그인 활성   | 없음                |
>>>>>>> Stashed changes
| `POSTGRES_DB`         | 아니요 | DB 이름                                     | `portal`            |
| `POSTGRES_USER`       | 아니요 | DB 사용자                                   | `portal`            |
| `TZ`                  | 아니요 | 시간대                                      | `Asia/Seoul`        |
| `BASE_PATH`           | 아니요 | 앱이 붙는 경로                              | (빈 값 = 루트)      |
<<<<<<< Updated upstream
| `TEST_LOGIN_PASSWORD` | 아니요 | 시험용 로그인 공통 비밀번호                 | (비밀값, 각자 설정) |
=======
>>>>>>> Stashed changes
| `ALERT_WEBHOOK_URL`   | 아니요 | 메신저 알림 웹훅 URL                        | (비밀값, 각자 설정) |
| `HOLIDAY_API_KEY`     | 아니요 | 공공데이터포털 특일 정보 API 키 (Encoding 키) | (비밀값, 각자 설정) |
| `DB_MEM_LIMIT`        | 아니요 | DB 컨테이너 메모리 상한                     | `1g`                |
| `BACKEND_MEM_LIMIT`   | 아니요 | 백엔드 컨테이너 메모리 상한                 | `1g`                |
<<<<<<< Updated upstream
| `DB_PORT`             | 아니요 | 로컬 전용 DB 포트 (override에서만 사용)     | `5432`              |
| `BACKEND_PORT`        | 아니요 | 로컬 전용 백엔드 포트 (override에서만 사용) | `8080`              |
=======
| `FRONTEND_MEM_LIMIT`  | 아니요 | 프론트 컨테이너 메모리 상한                 | `128m`              |
| `DB_PORT`             | 아니요 | 로컬 전용 DB 포트 (override에서만 사용)     | `5432`              |
| `BACKEND_PORT`        | 아니요 | 로컬 전용 백엔드 포트 (override에서만 사용) | `8080`              |
| `FRONTEND_PORT`       | 아니요 | 로컬 전용 웹 포트 (override에서만 사용)     | `3000`              |
>>>>>>> Stashed changes

## API 문서

- [API 명세서](docs/API_SPEC.md): 경로·요청·응답·권한 계약 초안
- [API 사용 가이드](docs/API_USAGE.md): 프론트엔드 호출 예제

## 기여 규칙

[CONTRIBUTING.md](CONTRIBUTING.md)를 따릅니다.
