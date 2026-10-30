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

TODO: Compose 구성 후 작성 (`docker compose up -d`)

## 환경변수

`.env.example`을 `.env`로 복사해서 사용합니다.

| 이름                  | 설명                                          | 기본값              |
| --------------------- | --------------------------------------------- | ------------------- |
| `TZ`                  | 시간대                                        | `Asia/Seoul`        |
| `BASE_PATH`           | 앱이 붙는 경로                                | (빈 값 = 루트)      |
| `AUTH_MODE`           | 로그인 방식. `test`일 때만 시험용 로그인 활성 | `test`              |
| `TEST_LOGIN_PASSWORD` | 시험용 로그인 공통 비밀번호                   | (비밀값, 각자 설정) |
| `ALERT_WEBHOOK_URL`   | 메신저 알림 웹훅 URL                          | (비밀값, 각자 설정) |
| `HOLIDAY_API_KEY`     | 공공데이터포털 특일 정보 API 키 (Encoding 키) | (비밀값, 각자 설정) |

## API 문서

- [API 명세서](docs/API_SPEC.md): 경로·요청·응답·권한 계약 초안
- [API 사용 가이드](docs/API_USAGE.md): 프론트엔드 호출 예제

## 기여 규칙

[CONTRIBUTING.md](CONTRIBUTING.md)를 따릅니다.
