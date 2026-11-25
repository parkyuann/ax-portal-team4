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

## 의존성 라이선스

실행에 들어가는 의존성(백엔드·프론트·NLP)과 실행 이미지·임베딩 모델의 라이선스는 [의존성 라이선스 목록](docs/LICENSES.md)에 있습니다. 의존성을 바꾸면 `infra/licenses/collect.sh`로 다시 모아 표를 고칩니다.

## 기여 규칙

[CONTRIBUTING.md](CONTRIBUTING.md)를 따릅니다.