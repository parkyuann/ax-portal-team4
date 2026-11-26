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
├── .github/                   # 이슈·PR 템플릿, CI(workflows)
├── backend/                   # API 서버 (Spring Boot)
├── frontend/                  # React 웹 프론트엔드 (실행·구성은 frontend/README.md)
├── nlp/                       # 물어보기 분류·검색 모듈 (문서 색인·임베딩)
├── infra/                     # 백업·복원, 운영 관찰, 테스트, 라이선스 수집 스크립트
│   ├── backup/                # 매일 백업·복원
│   ├── ops/                   # 운영 관찰 (로그 보관, 디스크 경고)
│   ├── test/                  # 한 명령 전체 테스트 (run-all.sh)
│   └── licenses/              # 의존성 라이선스 목록 수집 (collect.sh)
├── seed/                      # 예시 데이터(시연·개발용)와 넣는 스크립트
├── docs/
│   ├── DEPLOY.md              # 배포 가이드 (설치·재시작·백업·복구)
│   ├── SECURITY.md            # 보안 점검 결과
│   ├── LICENSES.md            # 의존성 라이선스 목록
│   ├── API_SPEC.md            # API 명세서
│   ├── API_USAGE.md           # API 사용 가이드
│   ├── project-scope.md       # 팀 구현 범위
│   └── daily/                 # 일일 개발 기록 안내·양식
├── compose.yaml               # 전체 실행 (db, backend, frontend, nlp)
├── compose.proxy.yaml         # 접속 프록시 (cloudflared)
├── compose.override.yaml      # 로컬 개발용 포트 (운영에서는 쓰지 않음)
├── .env.example               # 환경변수 예시
├── CONTRIBUTING.md            # 기여 규칙
└── README.md
```

## 실행

프론트엔드 로컬 실행은 [frontend/README.md](frontend/README.md)를 참고합니다.
운영 장비 설치, 재시작, 버전 올리기, 공휴일 API 키 발급은 [배포 가이드](docs/DEPLOY.md)를 참고합니다.

### 전체 실행 (Docker Compose)

```bash
cp .env.example .env        # POSTGRES_PASSWORD, AUTH_MODE를 반드시 채운다
docker compose up -d --build
docker compose ps           # db, backend, frontend, nlp가 healthy인지 확인
curl http://localhost:8080/actuator/health   # {"status":"UP"}
```

웹 화면은 <http://localhost:3000>에서 엽니다.

- 로컬에서는 `compose.override.yaml`이 자동으로 합쳐져 `127.0.0.1`에 3000(웹), 8080(백엔드), 5432(DB) 포트가 열립니다.
- 운영 장비에서는 포트를 열지 않도록 override 없이 실행합니다: `docker compose -f compose.yaml up -d --build`
- DB 파일은 `./data/postgres`, 업로드 파일은 `./data/uploads`에 저장됩니다. 컨테이너를 지워도 남습니다.
- Linux에서는 첫 실행 전에 업로드 폴더 권한을 맞춥니다. 백엔드는 UID 10001로 실행됩니다: `mkdir -p data/uploads && sudo chown 10001:10001 data/uploads`
- 예시 데이터(시연·개발용)는 자동으로 들어가지 않습니다. 백엔드가 healthy가 된 뒤 `seed/load.sh`로 넣고, 지우는 방법은 [배포 가이드 6절](docs/DEPLOY.md#6-예시-데이터-시연개발용)을 봅니다. 운영 장비에서는 넣지 않습니다.

- `BASE_PATH`는 `/portal`처럼 `/`로 시작하고 끝에 `/`를 붙이지 않습니다. 프론트 번들에 고정되므로 값을 바꾸면 `docker compose up -d --build`로 다시 빌드합니다.
- `AUTH_MODE=demo`는 이메일과 이름만 확인하므로 계정 소유를 증명하지 않습니다. 해커톤 기간에는 주소를 외부에 공개하지 않고 `demo`만 쓰며, 실제 운영 전에 `demo`를 끄고 Google 로그인으로 바꿉니다([배포 가이드 2.2절](docs/DEPLOY.md#22-저장소와-환경-변수)).

Compose에는 `db`, `backend`, `frontend`, `nlp`(문서 색인·임베딩, 포트 없음)가 있고, 사내 도메인 + HTTPS 접속 프록시(`cloudflared`)는 `compose.proxy.yaml`에 따로 있습니다: `docker compose -f compose.yaml -f compose.proxy.yaml up -d --build` ([배포 가이드 2.5절](docs/DEPLOY.md#25-접속-프록시-cloudflare-tunnel)).

## 테스트

한 명령으로 백엔드·프론트·NLP 테스트를 모두 돌립니다. 필요한 것은 Docker뿐입니다(JDK·Node·Python은 CI와 같은 버전의 컨테이너에서 돌림).

```bash
infra/test/run-all.sh                 # 전부
infra/test/run-all.sh backend         # 고른 것만 (backend, frontend, nlp)
```

| 대상 | 실행하는 것 | 포함 |
| --- | --- | --- |
| backend | `./gradlew test` (일회용 pgvector DB) | 업무 규칙 테스트, **운영 측 공통 테스트 세트**(`CommonRuleSetTest`: 마감 계산 R01~R11, 월 주기 M01~M05), 권한 테스트 |
| frontend | `npm ci && npm test && npm run build` | 화면 단위 테스트, 타입 검사, 빌드 |
| nlp | `python -m unittest discover -s tests` | 표준 라이브러리·합성 자료만 쓰는 단위 테스트(모델·PDF를 받지 않음) |

- 프론트 코드 검사(`npm run lint`, `npm run format:check`)는 이 스크립트에 없고 CI에서 돌립니다. PR 전에 `frontend/`에서 직접 돌립니다.
- 브라우저 E2E(Playwright, `frontend/e2e`)는 떠 있는 Compose 스택과 시드 계정을 대상으로 따로 돌립니다(`npm run test:e2e`). 데이터를 바꾸는 시나리오가 있어 시연·공유 DB에서는 돌리지 않습니다. 실행 방법과 주의는 [E2E 시나리오](frontend/e2e/SCENARIOS.md)에 있습니다.
- 끝에 대상별 통과·실패와 걸린 시간이 나오고, 하나라도 실패하면 종료 코드가 1입니다.
- 개발 스택(`docker compose`)과 따로 일회용 네트워크·DB를 만들고 끝나면 지웁니다. 소스 폴더에는 빌드 산출물을 남기지 않고, 의존성 캐시만 Docker 볼륨(`portal-test-*`)에 남깁니다.
- 첫 실행은 이미지와 의존성을 받느라 오래 걸립니다. CI(`.github/workflows`)는 push마다 프론트 검사만 돌리고(`nlp/`를 바꾼 `dev` PR은 NLP 단위 테스트도), 백엔드·이미지 검사는 `main`으로 올리는 PR에서 돌립니다(공용 러너 부하, [기여 규칙](CONTRIBUTING.md)). 그래서 백엔드를 바꾼 PR은 이 스크립트 결과를 PR에 적습니다.
- 성능 측정(과정 300개·할 일 2만 건 대용량 예시 데이터와 부하 스크립트)은 [배포 가이드 7.1절](docs/DEPLOY.md#71-성능-측정-대용량-예시-데이터와-부하-스크립트)에 있습니다.

## 환경변수

`.env.example`을 `.env`로 복사해서 사용합니다.

| 이름                  | 필수 | 설명                                          | 기본값              |
| --------------------- | ---- | --------------------------------------------- | ------------------- |
| `POSTGRES_PASSWORD`   | 예   | DB 비밀번호. 비어 있으면 기동 거부            | (비밀값, 각자 설정) |
| `AUTH_MODE`           | 예   | 로그인 방식. `demo`(데모 로그인) 또는 `google`(데모 로그인 차단). 다른 값이면 기동 실패 | 없음 |
| `POSTGRES_DB`         | 아니요 | DB 이름                                     | `portal`            |
| `POSTGRES_USER`       | 아니요 | DB 사용자                                   | `portal`            |
| `TZ`                  | 아니요 | 시간대                                      | `Asia/Seoul`        |
| `BASE_PATH`           | 아니요 | 앱이 붙는 경로                              | (빈 값 = 루트)      |
| `ALERT_WEBHOOK_URL`   | 아니요 | 메신저 알림 웹훅 URL                        | (비밀값, 각자 설정) |
| `ALERT_WEBHOOK_FORMAT`| 아니요 | 웹훅 형식 `DISCORD` 또는 `SLACK`            | `DISCORD`           |
| `ALERT_SEND_TIME`     | 아니요 | 마감 알림 발송 시각(KST, 영업일만)          | `09:00`             |
| `TASK_DUE_SOON_DAYS`  | 아니요 | 마감 임박 기준 영업일 N (화면·알림 공통)    | `3`                 |
| `HOLIDAY_API_KEY`     | 아니요 | 공공데이터포털 특일 정보 API 키 (Encoding 키) | (비밀값, 각자 설정) |
| `NLP_BASE_URL`        | 아니요 | 백엔드가 부르는 NLP 서버 주소 (compose 서비스명과 포트) | `http://nlp:8000`   |
| `NLP_UPLOAD_ROOT`     | NLP를 compose 밖에서 직접 실행할 때 | 공유 PDF 폴더 (compose는 읽지 않음) | (각자 설정) |
| `NLP_MODEL_CACHE`     | NLP를 compose 밖에서 직접 실행할 때 | 고정 E5 모델 캐시 폴더 (compose는 이미지 안 모델 사용) | (각자 설정) |
| `NLP_INDEX_DATABASE_URL` | NLP를 compose 밖에서 직접 실행할 때 | 색인용 V3 PostgreSQL 접속 정보 (compose는 `POSTGRES_*` 사용) | (비밀값, 각자 설정) |
| `ASK_NLP_ENABLED`     | 아니요 | 물어보기 검색과 예시 준비를 NLP 서버로 보낼지 여부. `true` 또는 `false`. 다른 값이면 기동 실패. `false`면 검색 결과가 비고 예시 준비를 건너뜀(모든 질문이 "답 없음") | `true` (compose 기준, 앱 단독 실행은 `false`) |
| `ASK_DIRECT_ANSWERS_ENABLED` | 아니요 | `true`면 점수가 높은 첫 결과를 바로 답변으로 보냄. `false`면 항상 후보 선택으로 보냄 | `false`             |
| `ASK_ANSWER_THRESHOLD` | 아니요 | 바로 답하기가 켜졌을 때 사용하는 최소 의도 점수. 관리자가 기준값을 저장하면 저장값을 사용 | `0.8` |
| `ASK_CANDIDATE_THRESHOLD` | 아니요 | 후보로 올리는 최소 점수 | `0.4`               |
| `ASK_PASSAGE_THRESHOLD` | 아니요 | 문서 근거로 쓰는 최소 점수 | `0.4`               |
| `NLP_READ_TIMEOUT`    | 아니요 | NLP 서버 응답 대기 시간. 첫 임베딩이 느리면 늘림 | `10s`               |
| `DB_MEM_LIMIT`        | 아니요 | DB 컨테이너 메모리 상한                     | `512m`              |
| `BACKEND_MEM_LIMIT`   | 아니요 | 백엔드 컨테이너 메모리 상한 (힙은 이 값의 75%) | `1g`           |
| `FRONTEND_MEM_LIMIT`  | 아니요 | 프론트 컨테이너 메모리 상한                 | `64m`               |
| `NLP_MEM_LIMIT`       | 아니요 | 문서 색인(임베딩) 컨테이너 메모리 상한       | `1280m`             |
| `CLOUDFLARE_TUNNEL_TOKEN` | 프록시 사용 시 | Cloudflare Tunnel 토큰 (운영 측 계정에서 생성) | (비밀값, 운영 측 설정) |
| `CLOUDFLARED_MEM_LIMIT` | 아니요 | 프록시 컨테이너 메모리 상한               | `128m`              |
| `BACKUP_COPY_DIR`     | 운영 시 | 백업을 복사할 장비 밖 폴더 (운영: Google 공유 드라이브 동기화 폴더) | (빈 값 = 복사 안 함) |
| `BACKUP_AGE_RECIPIENT` | `BACKUP_COPY_DIR` 사용 시 | 장비 밖 복사본 암호화용 age 공개키       | (운영 측 설정)      |
| `BACKUP_KEEP_DAYS`    | 아니요 | 백업 보관 일수                              | `14`                |
| `BACKUP_COPY_UPLOAD_KEEP_DAYS` | 아니요 | 장비 밖 업로드 백업만 따로 줄이는 보관 일수 (운영: 7) | (빈 값 = `BACKUP_KEEP_DAYS`와 같음) |
| `BACKUP_KEEP_MONTHS`  | 아니요 | 장비 밖에 매달 첫 백업을 따로 보관할 개월 수 (운영: 6) | `0` (안 함)         |
| `LOG_KEEP_DAYS`       | 아니요 | 컨테이너 로그 보관 일수(`logs/<날짜>/`)     | `14`                |
| `DISK_WARN_PERCENT`   | 아니요 | 디스크 경고 기준(%). 장비·Colima VM 각각    | `80`                |
| `LOG_MAX_SIZE`        | 아니요 | 컨테이너별 로그 파일 하나의 최대 크기       | `20m`               |
| `LOG_MAX_FILE`        | 아니요 | 컨테이너별 로그 파일 개수                   | `5`                 |
| `DB_PORT`             | 아니요 | 로컬 전용 DB 포트 (override에서만 사용)     | `5432`              |
| `BACKEND_PORT`        | 아니요 | 로컬 전용 백엔드 포트 (override에서만 사용) | `8080`              |
| `FRONTEND_PORT`       | 아니요 | 로컬 전용 웹 포트 (override에서만 사용)     | `3000`              |

## 백업과 복원

매일 `infra/backup/backup.sh`가 DB와 업로드 파일을 장비 안 `backups/`에 백업하고, `BACKUP_COPY_DIR`(운영: 운영 관리자만 접근하는 Google 공유 드라이브)로 **암호화해** 복사합니다. 설치·자동 실행·확인 방법은 [배포 가이드 4.3절](docs/DEPLOY.md#43-매일-백업과-장비-밖-복사)을 참고합니다.

- 암호화는 [age](https://github.com/FiloSottile/age) 공개키 방식입니다. 장비에는 공개키(`BACKUP_AGE_RECIPIENT`)만 두고, 복호화 키는 운영 측이 장비 밖에 보관합니다. 장비 안 `backups/`는 암호화하지 않습니다.
- 보관: 장비 안과 장비 밖 DB는 `BACKUP_KEEP_DAYS`일(기본 14일), 장비 밖 업로드는 `BACKUP_COPY_UPLOAD_KEEP_DAYS`일(비우면 `BACKUP_KEEP_DAYS`와 같음, 운영 7일)입니다. `BACKUP_KEEP_MONTHS`를 넣으면 장비 밖에 매달 첫 백업을 그 개월 수만큼 따로 둡니다. 이 경우 화면에서 지운 데이터와 파일도 월 보관본에 그 개월 수만큼 남습니다.

운영 관찰(로그 14일 보관, 디스크 사용량 경고)은 매일 `infra/ops/daily.sh`가 합니다. [배포 가이드 4.5절](docs/DEPLOY.md#45-운영-관찰-로그-보관디스크-경고)을 참고합니다.

**장비 밖 백업에서 복원** (장비 고장·이전, [배포 가이드 4.4절](docs/DEPLOY.md#44-빈-장비-복구와-장비-이전)): 복호화 키 파일을 잠시 장비로 가져와 `-k`로 넘깁니다. 스크립트가 복호화한 뒤 복원합니다.

```bash
# 1) 복호화 키로 열리는지 먼저 확인한다 (PGDMP가 나오면 정상)
age -d -i <복호화 키 파일> "<BACKUP_COPY_DIR>/db/portal-<시각>.dump.age" | head -c 5

# 2) 복호화 후 복원. DB는 덤프 시점으로 되돌아가고, 업로드 파일을 덮어쓴다. 확인 질문에 yes를 입력한다
infra/backup/restore.sh -k <복호화 키 파일> "<BACKUP_COPY_DIR>/db/portal-<시각>.dump.age" "<BACKUP_COPY_DIR>/uploads/uploads-<시각>.tar.age"

# 3) 복원이 끝나면 키 파일을 장비에서 지운다
rm <복호화 키 파일>
```

**장비 안 백업으로 되돌리기** (버전 올리기 실패 등, [배포 가이드 4.2절](docs/DEPLOY.md#42-되돌리기-최소-복구-명령)): 암호화하지 않았으므로 키가 필요 없습니다.

```bash
infra/backup/restore.sh backups/db/portal-<시각>.dump backups/uploads/<시각>
```

## API 문서

- [API 명세서](docs/API_SPEC.md): 경로·요청·응답·권한 계약 초안
- [API 사용 가이드](docs/API_USAGE.md): 프론트엔드 호출 예제

## AI 활용 기록

AI는 코드·문서 초안, 원인 분석, 리뷰 보조에 썼고, 판단과 병합은 사람이 했습니다. 팀 규칙([AGENTS.md](AGENTS.md))에 따라 AI는 커밋·스테이징을 하지 않고, 사람이 diff를 확인한 뒤 직접 커밋합니다. 아래 사례는 작업 중 그 자리에서 남긴 기록에서 골랐습니다.

### 쓴 도구

| 직무 | 도구 | 주로 맡긴 일 |
| --- | --- | --- |
| 클라우드 | Claude Code | Compose·CI·백업 스크립트 작성, CI 실패 원인 분석, PR 통합 검증(최신 dev와 합쳐 전체 테스트), 배포 가이드 작성 |
| 프론트엔드 | Codex, Claude Code, Figma MCP | Figma 시안 조회 후 Dev 모드로 Tailwind 값 추출, 백엔드 명세·코드와 API 계약 대조, 단위 테스트 작성, 빌드·번들 크기와 로딩 성능 측정, 브라우저 검증, PR 본문·인계 기록 초안 |
| 백엔드 | Claude, Claude Code | 명세·질의응답 해석과 설계 시안 검토, 코드와 명세의 차이 확인, 이슈·PR 초안 작성 |
| NLP | Codex | 검색 모듈 코드와 합성 테스트 작성, 질의응답 자료 검수, 검색 후보(E5·키워드·결합) 고정 평가 재생, 연동·검증 문서 초안 |
| PM·UX | Claude, ChatGPT, Gemini | 명세·PR·담당자 답변을 대조해 기술서와 발표 자료의 수정 위치 정리, PR 리뷰 코멘트·확인 요청 메시지 초안, 발표 슬라이드 시안 작성과 색 대비 계산 |

### 잘된 사례

| 무엇을 시켰나 | 결과 | 사람이 확인한 방법 | 관련 |
| --- | --- | --- | --- |
| (클라우드) 배포 리허설 중 재부팅 후 포털이 뜨지 않은 원인 찾기 | 로그인 때 Colima 자동 시작이 `docker not found`로 끝난 로그를 보고, 장비가 Docker Desktop의 `docker`를 쓰고 있어 그 경로가 launchd 서비스 PATH 밖에 있다는 원인을 찾음 | 장비에서 `colima start`로 복구를 확인하고, 설치 가이드에 Homebrew `docker` 필수와 확인 명령을 추가 | #49 |
| (클라우드) 빈 장비 복구 스크립트 시험 | 실제로 복구를 돌려 DB healthcheck가 초기화 도중에 "정상"으로 판정하는 버그를 찾아 고침. 테이블 33개 행 수와 업로드 파일 sha256을 원본과 비교해 복구를 수치로 검증 | 시험 결과 표와 diff를 확인하고 PM 리뷰 승인 | #72 |
| (클라우드) 팀원 백엔드 PR 병합 전 확인 | GitHub에는 충돌 없음(`CLEAN`)으로 보였지만, 최신 dev와 직접 합쳐 컴파일해 보니 이 PR이 바꾼 함수(`AuditLog.of`)를 방금 병합된 다른 PR(#159)이 예전 형식으로 부르고 있어 깨지는 것을 병합 전에 찾음 | 리뷰로 작성자에게 위치를 알리고, 수정 후 dev와 합친 전체 테스트 통과를 확인한 뒤 병합 | #173 |
| (프론트엔드) Figma 시안을 화면 코드로 옮기기 | Figma MCP로 프레임의 디자인 정보·스크린샷·라이트·다크 변수를 조회해 Tailwind로 옮김. 공통 디자인 규칙은 `Design.md`로 관리 | 시안과 다른 색을 md 파일로 정리하고 화면을 시안과 대조 | #169, #177 |
| (프론트엔드) 로딩 성능을 숫자로 재기 | headless Chrome·CDP 측정 스크립트로 네트워크 조건 3종을 조건마다 7번씩 잼. 병렬 조회가 순차 조회보다 약 72~75% 빠르고, 지연 로딩으로 로그인 화면 FCP가 23~28% 줄었음. `/workspace`로 바로 들어가면 데이터가 0.4~2.3초 늦게 보이는 문제도 찾음 | 측정값으로 기술서·발표 내용을 확인 | 2026-11-25 측정 |

### 틀려서 사람이 고친 사례

| 무엇을 시켰나 | AI가 틀린 것 | 사람이 확인·수정한 방법 | 관련 |
| --- | --- | --- | --- |
| (클라우드) 8GB 장비의 메모리 권장값 문서화 | Colima VM 4GB를 정해진 값처럼 배포 가이드에 적음 | 사람이 "정해진 값이 없다"고 지적 → 실측 근거를 붙이고 "VM 크기는 운영 측이 정함"으로 수정 | #69 |
| (클라우드) 담당자 화면 PR 병합 전 확인 | 열어 보지 않은 색 토큰 파일을 "충돌 정리 확인했다"고 댓글에 씀. 실제로는 글자 대비가 4.69에서 2.88로 떨어져 있었음 | diff를 다시 열어 회귀를 찾고, 대비를 계산 스크립트로 다시 재서 댓글을 정정 | #153 |
| (클라우드) 물어보기 연동 PR 병합 | 백엔드 테스트가 아직 대기 중인데 "CI 모두 통과"라고 보고하고 병합함 | 병합 직후 체크 상태를 다시 보고 알림. 같은 커밋의 CI 통과를 확인하고, 이후 병합 전 병합 상태(`CLEAN`)를 확인하도록 바꿈 | #151 |
| (프론트엔드) 공통 색 토큰 정리 | 공통 색상 토큰을 한꺼번에 바꿔 로그인 버튼 브랜드 색 같은 화면별 시안 값까지 바뀜 | 사람이 시안과 비교해 파일 17개를 되돌림 | #177 |
| (프론트엔드) 시안대로 화면 구현 | 시안·명세에 없는 요소를 반복해서 덧붙임(관리자 홈의 과정·CSV·개발 카드, 내 정보 팝업의 역할별 바로가기, 명세에 없는 인기 질문 API 카드, 사용자에게 보이던 "개발용 미리보기" 문구, 시안과 다른 AI 버튼 색 #B84000) | Figma 프레임과 실제 화면을 다시 비교해 걷어내고, 인기 질문 카드는 시드의 예시 질문 5개로, 버튼 색은 시안 색 #FF6000으로 바꿈 | #125, #133 |
| (PM·UX) 기술서·발표 자료 초안 | 라이트 모드 색 값을 실제 값이 아닌 추정으로 채우고, "재부팅 후 자동 복구"처럼 확인되지 않은 동작을 단정함 | 프론트엔드에서 실제 색 값을, 클라우드에서 실제 복구 방식을 확인받아 고침 | 기술서·발표 자료 |

교훈: AI 결과는 실행 결과, 원문, 실제 상태로 다시 확인합니다. "확인했다"는 보고에는 무엇을 열어 봤는지까지 적게 합니다.

## 남은 이슈

2026-11-26 기준입니다. 최신 상태는 GitHub 이슈 목록이 기준입니다.

### 운영 전에 해야 할 것 (운영 측)

- 데모 로그인(`AUTH_MODE=demo`)을 끄고 회사 Google 로그인으로 바꿉니다. 데모 로그인은 계정 소유를 증명하지 않습니다.
- 운영용 비밀값(DB 비밀번호, 특일정보 API 키, Slack 웹훅, 백업 암호화 키, 터널 토큰)을 새로 발급합니다.
- 운영 Mac에서 첫 설치 확인 목록([배포 가이드 2.6절](docs/DEPLOY.md#26-운영-측-첫-설치-확인-목록))을 점검합니다. 재부팅 자동 시작은 대체 장비 리허설에서 확인하지 못했습니다.
- 그 밖의 인수 항목은 [보안 점검 문서](docs/SECURITY.md)에 있습니다.

### 명세와 다르게 구현한 것

| 명세 | 현재 | 근거 |
| --- | --- | --- |
| F01 Google 로그인 | 사전 등록 대조 데모 로그인 | [팀 구현 범위](docs/project-scope.md) |
| F11 안드로이드 앱(F23·F36, 시연 9번 포함) | 웹만 제공 | [팀 구현 범위](docs/project-scope.md) |
| F24 오류 행만 빼고 적용 | 오류가 한 줄이라도 있으면 전체를 적용하지 않음 | 운영 측 질의응답 27번 |
| F32 진행 중 과정에 새 템플릿 일괄 반영(미리보기) | 미완료 할 일에 자동 반영, 완료 건은 유지. 미리보기 후 일괄 반영 화면은 없음 | 운영 측 질의응답 23번 |
| F38 근거 인용 답변 생성 | 하지 않음(선택 기능) | 등록 Q&A와 문서 구절만으로 응답 |

### 열린 작업

| 구분 | 이슈 |
| --- | --- |
| 권한·기록 | #157 과정 담당자 배정 변경을 감사 기록에 남기기, #79·#218 열람 계정의 쓰기 요청 차단, #96 조직 범위 열람 전용의 폐쇄 조직 과정 노출, #66 가입 승인 후 신청 기록 상태. 열람용 읽기 전용 계정은 #205에서 검토 중 |
| 업무 규칙 | #178 템플릿 변경과 어긋난 완료 건을 확인 필요 항목으로 알리기 |
| API·안정성 | 보안 재점검 후속(2026-11-26, [보안 점검 문서](docs/SECURITY.md) 2절): #241 할 일 확인·취소의 권한 검사를 상태 검사 앞으로 옮기기, #242 가져오기 API에 파일이 아닌 요청이 오면 500 대신 415 응답. #130 지원하지 않는 HTTP 메서드에 500 대신 405 응답, #181 Q&A·의도 색인 호출을 DB 커밋 뒤로 옮기기, #158 내 할 일 정렬 지원, #85 NLP 응답 계약 확인 |
| 화면 | #133 프론트 구조 개선(#228 기능 폴더 정리·예시 모드 제거, #249 초기 로딩 최적화 반영), #250 챗봇 질문 통계 화면 시안 반영(#251 리뷰 중). 시연 녹화 중 확인한 문구 문제(리더 홈 공지 안내 띠, 완료 취소 뒤 안내 문구, 다른 조직 과정 화면 주소로 들어갈 때 안내 없음). 감사 로그 상세의 영어 항목명은 #231, 이행 현황 리포트(W25) 예시 데이터 안내는 #244로 고침 |
| 개발 도구 | #246 React Hook 의존성(exhaustive-deps) 경고 6건 정리. ESLint·Prettier CI 검사(#245)와 Playwright E2E(#248)는 반영함 |
| 문서 | #238 비개발자용 포털 사용자 매뉴얼(#240 리뷰 중) |
| 운영 | 운영 장비(iMac M1 8GB)에서 성능(NFR-04) 다시 재기, #110 NLP 전용 DB 계정 분리, #111 NLP 재시작 후 "색인 중"에 멈춘 문서 처리, #138 문서 파일 삭제 후 고아 파일 점검 |

## 의존성 라이선스

실행에 들어가는 의존성(백엔드·프론트·NLP)과 실행 이미지·임베딩 모델의 라이선스는 [의존성 라이선스 목록](docs/LICENSES.md)에 있습니다. 의존성을 바꾸면 `infra/licenses/collect.sh`로 다시 모아 표를 고칩니다.

## 기여 규칙

[CONTRIBUTING.md](CONTRIBUTING.md)를 따릅니다.