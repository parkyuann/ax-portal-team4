# 배포 가이드

운영 장비에 포털을 설치하고, 재시작·버전 올리기·보안 수정 반영·복구를 하는 방법입니다.

- **읽는 사람**: 1~6절과 8절은 운영 장비를 맡는 운영 담당자, 7절은 코드를 고치는 개발자용입니다. 운영 담당자는 7절을 건너뛰어도 됩니다.
- **작성 기준**: `dev` `6cfabd5`(2026-11-06), 접속 프록시(2.5절)는 `5f50fc4`(2026-11-10). 실제로 동작하는 구성(`db`, `backend`, `frontend`, `nlp`, `cloudflared`)만 적고, 아직 없는 기능은 [9절](#9-아직-없는-것)에 모았습니다.
- **Mac 리허설(#49, 2026-11-22)**: `dev` `12af1cd`를 팀원 Mac(Apple M5, 메모리 16GB, macOS Tahoe 26.5.2, Colima CPU 4·메모리 4GB·디스크 60GB·`vz`)에 처음부터 설치해 이 가이드대로 확인했습니다. 운영 Mac(M1)이 아닌 같은 arm64 장비의 대체 확인이고, 결과는 각 절의 "M5 리허설"에 적었습니다. 리허설에서는 로컬 개발용 `compose.override.yaml`을 함께 써서 `127.0.0.1` 포트가 열려 있었습니다.

| 역할 | 하는 일 |
| --- | --- |
| 운영 담당 | 설치, 재시작, 버전 올리기, 백업·복구, 백업 파일을 장비 밖 저장소로 복사 |
| 특일정보 키 담당 | 공공데이터포털 키 발급·교체(2.3절). 운영 담당이 겸해도 됩니다 |
| 개발 담당 | 코드 수정, CI·보안 점검 실패 대응. 인수 전에는 4조 클라우드 담당, 인수 후에는 운영 측 개발팀 |

## 1. 전제

| 항목 | 내용 |
| --- | --- |
| 운영 장비 | 사내 iMac 1대(Apple M1, 메모리 8GB) + Colima(Mac에서 Docker 컨테이너를 돌리는 무료 프로그램). CI 잡은 포털과 분리된 환경에서 돌립니다(운영 측 계획, 2026-11-11) |
| 다른 장비 | Linux에서도 같은 명령으로 실행됩니다. linux/arm64는 CI(운영 측 공용 ARM64 러너)가 `main`으로 올리는 PR마다 이미지를 빌드해 확인합니다. linux/amd64는 베이스 이미지가 지원하고 로컬(Windows x86_64) 빌드로 확인했지만 CI에서는 검증하지 않습니다. |
| 메모리 | 포털 몫 최소 약 3.4GB(1.1절). Colima VM 크기는 운영 측이 정합니다. 서비스별 상한은 `.env`에서 조정 |
| 데이터 위치 | DB는 `./data/postgres`, 업로드 파일은 `./data/uploads`. bind mount(컨테이너 밖 장비의 일반 폴더를 연결하는 방식)라 컨테이너를 지워도 남습니다. |
| 외부 접속 | 운영 구성은 장비 포트를 하나도 열지 않습니다. 사내 도메인·HTTPS 접속은 접속 프록시(`compose.proxy.yaml`, 2.5절)로 붙입니다. |

운영 장비에서는 항상 `-f compose.yaml`을 붙여 실행합니다. 붙이지 않으면 로컬 개발용 `compose.override.yaml`이 합쳐져 포트가 열립니다.

### 1.1 메모리 권장값 (운영 장비 8GB)

운영 장비는 메모리 8GB를 macOS와 Colima VM이 나눠 씁니다. 서비스별 상한은 모두 `.env`로 바꿀 수 있고, 기본값이 아래 권장값입니다. Colima VM 크기는 운영 측이 정하며, 아래는 포털이 필요로 하는 양입니다.

| 대상 | 권장값 | 설정 | 근거 (실측) |
| --- | --- | --- | --- |
| Colima VM (포털 몫) | 최소 약 3.4GB (제안 4GB) | 운영 측이 정함 (2.1절 예시) | 아래 컨테이너 상한 합계 약 2.9GB + VM 자체(리눅스 커널, Docker) 약 0.5GB(추정, 실측 아님). |
| `db` | `512m` | `DB_MEM_LIMIT` | 부하 중 최대 45MiB. 데이터가 늘어날 것(연 30만~50만 행)과 쿼리·정리 작업 여유를 둠 |
| `backend` | `1g` | `BACKEND_MEM_LIMIT` | 힙은 상한의 75%(Dockerfile `MaxRAMPercentage=75`), 나머지 25%가 힙 밖(metaspace·스레드 등) 몫. 768m에서는 힙 밖 몫이 192MiB뿐이라 Spring Boot의 힙 밖 사용량(보통 150~200MiB)에 여유가 거의 없었고, 물어보기를 켠 상태에서 625MiB(81%)까지 올라가 1g로 올림(힙 768MiB, 힙 밖 256MiB). JVM은 힙을 상한 가까이 채운 뒤 정리하므로 사용률(%)보다 OOMKilled 여부로 판단 |
| `frontend` | `64m` | `FRONTEND_MEM_LIMIT` | nginx 정적 파일과 API 전달. 부하 중 최대 약 17MiB |
| `nlp` (문서 색인, 임베딩) | `1280m` | `NLP_MEM_LIMIT` | 같은 구성(sentence-transformers 6.2.0 + PyTorch CPU, `multilingual-e5-small`, 스레드 4)을 컨테이너에서 실행: 라이브러리 로드 약 420MiB, 모델 로드 후 약 790MiB, 색인 중 최대 약 1,010MiB. 상한 1g에서는 98%까지 차서 여유가 없음. 명세 상한은 2GB |
| `cloudflared` (접속 프록시, 2.5절) | `128m` | `CLOUDFLARED_MEM_LIMIT` | 터널 연결만 유지하는 단일 프로그램. 따로 재지 않았고 #49 리허설 때 잽니다 |
| 합계 | 약 2.9GB | | 위 5개(3,008MiB). 상한은 최대치이고 실제 사용량은 이보다 적음(M5 리허설 최대 합계 약 1.6GB). Colima VM에 이 합계와 VM 자체 몫이 들어가야 합니다 |

- 측정 방법: 로컬(Windows x86_64, Docker Desktop)에서 예시 데이터를 넣고, 로그인 세션 하나로 조회 API를 동시 20개씩 약 50초 동안 반복 호출하면서 `docker stats`로 1초마다 기록했습니다(2026-11-10). 권장값(512m·768m·64m)에서 `backend` 최대 398MiB, `db` 45MiB, `frontend` 17MiB였고, 더 낮춘 상한(`db` 256m, `backend` 512m)에서도 OOM(메모리 초과로 강제 종료)이나 재시작은 없었습니다.
- 예전 `.env`(#69 이전 값 `DB_MEM_LIMIT=1g`, `FRONTEND_MEM_LIMIT=128m`)를 그대로 쓰면 그 값이 기본값보다 우선합니다. 운영 장비의 `.env`는 위 권장값으로 바꿉니다.
- M5 리허설(arm64, 2026-11-22): 예시 데이터에서 조회 API 동시 20개 × 약 50초와 PDF 색인을 함께 돌리며 `docker stats`를 10초 간격으로 기록했습니다. 최대 `db` 106MiB, `backend` 568MiB(상한 768m의 74%), `frontend` 17MiB, `nlp` 938MiB(상한 1280m의 73%)였고, 요청은 모두 200, OOMKilled는 없었습니다. **`backend`가 상한의 74%까지 올라가므로 운영에서 지켜볼 값입니다.** JVM은 힙을 상한 가까이 채운 뒤 정리하므로, 올릴지는 사용률보다 아래의 `OOMKilled` 여부와 재시작 횟수로 판단합니다.
- 물어보기를 켜고 동시 부하까지 건 상태(로컬 Windows x86_64, dev `4b1ed98`, 2026-11-26): 7.1절 대용량 예시 데이터(할 일 22,080건)에서 PDF 색인, 물어보기 질문 반복(573회), 조회 API 부하를 한꺼번에 돌리며 `docker stats`를 기록했습니다. 최대 `nlp` 1,044.5MiB(상한 1280m의 82%), `backend` 749.7MiB(상한 1g의 73%), `db` 100MiB, `frontend` 19.8MiB였고, 같은 순간 4개 합계 최대는 1,914MiB였습니다. OOMKilled와 재시작은 없었습니다. 실제 사용량이 상한 합계(약 2.9GB)보다 작아도 VM 크기는 상한 합계 기준으로 잡습니다. 상한은 각 서비스가 쓸 수 있는 최대치라 색인과 질문이 겹치는 순간 합계가 올라가기 때문입니다.
- 물어보기를 켠 상태(`ASK_NLP_ENABLED=true`, 로컬 Windows x86_64, 2026-11-25): 예시 데이터에서 물어보기 질문을 차례로 보내 질문 검색·후보 선택을 돌리며 `docker stats`로 봤습니다. 최대 `nlp` 992MiB(상한 1280m의 78%), `backend` 625MiB(상한 768m의 81%)였습니다. 질문 하나의 응답은 0.1~0.6초였습니다. 동시 부하는 걸지 않았습니다. 이 결과와 힙 밖 여유를 보고 `backend` 기본 상한을 `1g`로 올렸습니다(위 표). 운영 Mac 값은 운영 측이 첫 설치(2.6절 2번) 때 물어보기를 켠 상태로 잽니다.
- 한계: 운영 장비(M1, 8GB)에서 잰 값이 아니고, 데이터도 예시 규모입니다. 물어보기를 켜고 동시 부하를 건 측정은 개발 PC(x86_64)에서만 했습니다. 운영 측 첫 설치와 성능 시험 때 `docker stats`로 다시 재서 이 표를 고칩니다.
- 상한에 닿으면 컨테이너가 강제 종료되고 `restart` 정책으로 다시 뜹니다. `docker inspect -f '{{.State.OOMKilled}}' <컨테이너>`가 `true`면 그 서비스의 상한을 올립니다.

## 2. 처음 설치

### 2.1 Colima (Mac)

```bash
brew install colima docker docker-compose
# VM 자원은 운영 장비 기준. 옵션 이름은 Colima 버전에 따라 다를 수 있어 공식 문서 확인 필요
colima start --cpu 4 --memory 4 --disk 60 --vm-type vz   # 운영 Mac(8GB) 제안값. VM 크기는 운영 측이 정함. 근거는 아래와 1.1절
docker info --format '{{.Architecture}}'   # aarch64 이면 Apple Silicon 네이티브로 실행 중
```

`docker compose` 명령이 없다고 나오면 Homebrew의 `docker-compose` 설치 안내(플러그인 경로 설정)를 따릅니다.

- **VM 메모리는 운영 측이 정합니다. 운영 Mac(메모리 8GB)에는 `--memory 4`를 제안합니다.** 포털 몫은 최소 약 3.4GB입니다(1.1절: 컨테이너 상한 합계 약 2.9GB + VM 자체 약 0.5GB, 추정). 4GB면 포털에 약 0.6GB 여유가 남고 macOS에도 약 4GB가 남습니다. 운영 Mac에서 잰 값이 아니므로 첫 설치 때 2.6절 목록대로 `docker stats`로 다시 확인합니다.
- 메모리를 바꾸려면 `colima stop` 뒤 `colima start --memory <GB>`로 다시 시작합니다. 컨테이너는 Colima가 뜨면 다시 뜹니다(3절).

- **`docker`는 반드시 Homebrew로 설치합니다.** Docker Desktop이 함께 깔린 장비에서 Docker Desktop의 `docker`를 쓰면, 재부팅 후 Colima 자동 시작(3절)이 `docker not found`로 실패합니다. 그 경로가 launchd 서비스의 PATH 밖에 있기 때문입니다(M5 리허설). `which docker`가 `/opt/homebrew/bin/docker`인지 확인합니다.
- Docker Desktop이 함께 깔린 장비는 `docker`가 어느 쪽에 붙는지도 봅니다. `docker context ls`에서 `colima` 줄에 `*`가 있어야 합니다. 없으면 `docker context use colima`. Colima를 다시 시작한 뒤 context가 `desktop-linux`로 바뀌면 스택이 없는 것처럼 보이고, 다시 띄우려 하면 포트가 충돌합니다. 두 엔진에 같은 스택이 하나씩 떠 있으면 `127.0.0.1:3000`과 `localhost:3000`이 서로 다른 버전으로 연결될 수 있습니다(시연 녹화 때 옛 화면이 보인 원인, 2026-11-26). 한쪽 엔진의 스택은 내리고 Docker Desktop은 종료합니다.
- M5 리허설: `colima`·`age` 설치와 Colima 시작까지 약 4분(Homebrew는 미리 있음).

### 2.2 저장소와 환경 변수

```bash
git clone <팀 저장소 주소> ax-portal && cd ax-portal
cp .env.example .env
```

`.env`에서 반드시 채울 값:

| 이름 | 설명 |
| --- | --- |
| `POSTGRES_PASSWORD` | DB 비밀번호. 비어 있으면 기동을 거부합니다. |
| `AUTH_MODE` | 로그인 방식. `demo` 또는 `google`만 허용하고, 다른 값이면 백엔드가 뜨지 않습니다. **지금 로그인이 되는 값은 `demo`뿐입니다**(아래 주의). |
| `HOLIDAY_API_KEY` | 특일정보 API 키(2.3절). 없어도 기동은 되지만 공휴일이 자동으로 들어오지 않습니다. |
| `ALERT_WEBHOOK_URL` | 마감 알림을 보낼 메신저 채널 웹훅 주소. 디스크 경고(4.5절), 백업 실패 알림(4.3절), 공휴일 갱신 실패 알림(2.3절)도 같은 채널로 갑니다. 비어 있으면 알림만 보내지 않고 서비스는 정상으로 뜹니다. |
| `ALERT_WEBHOOK_FORMAT` | `DISCORD`(시연) 또는 `SLACK`(운영). 웹훅 주소와 같은 메신저로 맞춥니다. |
| `ASK_NLP_ENABLED` | 물어보기를 쓰려면 `true`(`.env.example` 기본값)로 둡니다. `false`면 질문 검색이 NLP로 가지 않아 모든 질문이 "답 없음"이 됩니다. 예전 `.env`를 이어 쓰면 그 값이 우선하므로 확인합니다. |
| `ASK_ANSWER_THRESHOLD` | 관리자가 값을 저장하기 전 사용할 바로 답 최소 의도 점수입니다. 기본값은 `0.8`입니다. 평가 화면에서 저장한 값은 모든 사업에 적용되며 설정 파일에 포함됩니다. `ASK_DIRECT_ANSWERS_ENABLED`의 기본값은 `false`입니다. |

> **주의: 로그인 방식(`AUTH_MODE`)**
> - 인수 시점에 구현된 로그인은 이메일·이름 확인 방식(`demo`)뿐입니다. 회사 Google 계정 로그인은 운영 측이 붙이기로 했습니다.
> - `demo`는 계정 소유를 증명하지 않습니다. 등록된 이메일과 이름을 아는 사람은 누구나 그 사람으로 로그인할 수 있습니다.
> - 해커톤 기간에는 운영 측 결정(2026-11-10)에 따라 앞단 인증 없이 `demo`만 쓰고, 접속 주소를 외부에 공개하지 않습니다(2.5절). 주소를 아는 사람은 등록된 사용자로 로그인할 수 있으므로, 실제 운영 전에 `demo`를 끄고 Google 로그인으로 바꿉니다.
> - **데모 로그인 차단**: `.env`를 `AUTH_MODE=google`로 바꾸고 `docker compose up -d`로 백엔드를 다시 만듭니다. 데모 로그인 요청은 404로 거부됩니다. Google 로그인이 붙기 전에 바꾸면 **아무도 로그인할 수 없습니다**. 세션을 백엔드 메모리에 두므로 백엔드를 다시 만들면 이미 로그인한 사람도 모두 로그아웃됩니다.
> - 운영 측 질의응답(2026-11-10)과 예시 데이터 안내에 나오는 `AUTH_MODE=test`(시험용 로그인)는 이 저장소의 `demo`와 같은 뜻입니다. 값은 `demo`로 적습니다. `test`를 넣으면 아래처럼 백엔드가 뜨지 않습니다.
> - `demo`·`google` 외의 값(오타 포함)이면 백엔드가 기동하지 않고 재시작을 반복합니다. `docker compose -f compose.yaml logs backend`에 `AUTH_MODE는 demo 또는 google이어야 합니다` 메시지가 남습니다.

전체 목록과 기본값은 [README 환경변수 표](../README.md#환경변수)에 있습니다. `.env`는 저장소에 올리지 않습니다.

Linux에서는 첫 실행 전에 업로드 폴더 소유자를 맞춥니다. 백엔드는 UID 10001로 실행됩니다.

```bash
mkdir -p data/uploads && sudo chown 10001:10001 data/uploads
```

### 2.3 특일정보 API 키 (운영 측이 직접 발급)

공휴일은 공공데이터포털의 한국천문연구원 특일 정보 API에서 받습니다. 키는 개인 계정에 묶이므로 **운영 장비용 키는 운영 측 키 담당이 직접 발급**합니다. 팀원 개인 키를 운영에 쓰지 않습니다.

1. 공공데이터포털(data.go.kr)에 로그인해 "한국천문연구원_특일 정보"를 활용 신청합니다. 메뉴 이름은 바뀔 수 있습니다.
2. 승인되면 마이페이지의 **일반 인증키(Encoding)**를 `.env`의 `HOLIDAY_API_KEY`에 넣습니다.
3. 백엔드를 다시 만듭니다: `docker compose -f compose.yaml up -d backend`

동작 방식:

- 백엔드가 뜰 때와 매일 04:00(KST)에 올해부터 2년 뒤까지의 공휴일을 받아 제공 측과 맞춥니다. 새로 생긴 공휴일은 추가하고, 제공 측에서 빠진 공휴일(취소·날짜 변경)은 지웁니다. 응답이 기존의 절반 미만이면 장애로 보고 삭제는 건너뜁니다. 회사 휴무일은 건드리지 않습니다. 놓친 실행은 다음 기동 때 메워집니다.
- 외부 호출이 실패해도 기존 공휴일은 지우지 않습니다. 관리자는 화면(OPS04)에서 수동 갱신할 수 있고, 키가 없으면 503으로 알려 줍니다.
- 자동 갱신이 실패하면 마감 알림과 같은 채널(`ALERT_WEBHOOK_URL`)로 `[공휴일 갱신 실패]`와 마지막 성공일을 보냅니다. 실패가 이어지면 키 만료(공공데이터포털 마이페이지의 활용 기간)나 제공 측 장애를 확인합니다. 그동안 새 공휴일이 마감 계산에 들어가지 않으므로, 급한 휴일은 회사 휴무일로 직접 추가합니다. 키가 비어 있으면 갱신과 알림을 모두 건너뜁니다.
- 키 담당이 바뀌면 새 담당이 키를 발급받아 `.env`를 바꾸고 위 3번을 다시 실행합니다.
- 키를 채팅·문서·이슈에 붙여 넣지 않습니다.

### 2.4 실행과 확인

```bash
docker compose -f compose.yaml up -d --build
docker compose -f compose.yaml ps        # db, backend, frontend, nlp 모두 (healthy) 인지 확인
docker compose -f compose.yaml logs backend --tail 50
```

- **`up`에는 항상 `-d`를 붙입니다.** `-d` 없이 띄우면 터미널에 로그가 이어지고, 그 상태에서 `Ctrl+C`를 누르면 스택 전체가 멈춥니다. 데이터는 그대로이니 `up -d`로 다시 띄웁니다.
- 빈 DB면 백엔드가 뜨면서 Flyway(DB 구조를 버전별로 바꾸는 도구)가 스키마를 최신 상태로 만듭니다. 별도 마이그레이션 명령은 없습니다.
- M5 리허설: 첫 `up -d --build`에서 모두 healthy까지 2분 7초. 설치 직후 Colima VM 디스크는 이미지 한 벌 약 4.4GB(추정)와 빌드 캐시 6.8GB였습니다. 빌드 캐시는 4.5절대로 지울 수 있습니다.
- `backend`는 DB 연결까지 포함한 상태 확인(`/actuator/health`)이 성공해야 healthy가 됩니다. 첫 기동은 1분 정도 걸립니다.
- `BASE_PATH`(앱이 붙는 경로, 예: `/portal`)는 프론트 번들에 고정되므로 값을 바꾸면 `--build`로 다시 빌드합니다.
- `nlp`(문서 색인)는 첫 빌드 때 PyTorch(CPU)와 고정 임베딩 모델(`intfloat/multilingual-e5-small`, 리비전 고정)을 받아 이미지에 넣습니다. 첫 빌드만 몇 분 더 걸리고, 실행 중에는 외부에서 아무것도 받지 않습니다.
- `nlp`는 backend만 부르는 내부 서비스라 호스트 포트를 열지 않고 접속 프록시에도 노출하지 않습니다. 업로드 폴더(`./data/uploads`)는 읽기 전용으로만 봅니다.

### 2.5 접속 프록시 (Cloudflare Tunnel)

사내 도메인 + HTTPS 접속은 `compose.proxy.yaml`의 `cloudflared`가 맡습니다. cloudflared가 장비 안에서 Cloudflare로 먼저 연결을 맺으므로 장비 포트를 열지 않습니다.

```
브라우저 ─HTTPS─ Cloudflare ─ cloudflared ─HTTP─ frontend(nginx) ─ backend
```

**운영 측(Cloudflare 계정 주인)이 할 일**

1. Cloudflare 대시보드에서 Tunnel을 만들고, 사내 호스트명과 경로를 서비스 주소 `http://frontend:8080`으로 연결합니다. 도메인과 경로는 운영 측이 정합니다.
2. `.env`에 값을 넣습니다. 토큰이 있으면 누구나 이 Tunnel에 연결할 수 있으므로 채팅·이슈에 붙이지 않습니다.

   | 이름 | 값 |
   | --- | --- |
   | `CLOUDFLARE_TUNNEL_TOKEN` | 1번에서 받은 Tunnel 토큰 |
   | `BASE_PATH` | 포털을 하위 경로에 붙이면 그 경로(예: `/portal`), 루트면 비움. 대시보드의 경로와 같아야 합니다 |

**실행과 확인**

```bash
docker compose -f compose.yaml -f compose.proxy.yaml up -d --build
docker compose -f compose.yaml -f compose.proxy.yaml ps   # cloudflared까지 (healthy)
```

- 브라우저에서 `https://<사내 호스트명><BASE_PATH>/`가 열리고 로그인되면 정상입니다.
- 프록시를 끄려면 `-f compose.proxy.yaml`을 빼고 다시 실행합니다(`docker compose -f compose.yaml up -d --remove-orphans`).
- 같은 도메인에 다른 서비스를 하위 경로로 붙일 때는 그 서비스를 `ax-portal` 네트워크에 연결하고, 대시보드에서 그 경로를 그 서비스 주소로 보내는 규칙을 추가합니다.

**로그인과 외부 공개**

해커톤 기간에는 시험용 로그인(`AUTH_MODE=demo`, 2.2절)만 쓰고 외부에 공개하지 않으므로 앞단 인증은 두지 않습니다(운영 측 확인, 2026-11-10). 외부에 공개하기 전에 시험용 로그인을 끄고 운영 로그인으로 바꿉니다.

**프록시 뒤 동작 방식**

- nginx가 `X-Forwarded-Proto`를 backend에 넘기고, backend는 사설 주소(Docker 네트워크)에서 온 이 헤더로 HTTPS 여부를 판단합니다(`server.forward-headers-strategy=native`).
- HTTPS로 들어온 요청이면 세션 쿠키가 `Secure; HttpOnly; SameSite=Lax`로 나갑니다. 프록시 없이 `http`로 접속하면 `Secure`가 빠집니다(로컬 개발용).
- 세션은 마지막 요청 후 4시간, 로그인 후 최대 12시간이 지나면 만료되고 다음 요청이 401 `SESSION_EXPIRED`입니다(#71, 운영 측 질의응답 기준). 값은 `backend/src/main/resources/application.properties`의 `server.servlet.session.timeout`, `app.session.max-age`입니다.
- 확인 상태: 로컬(Windows, Docker Desktop)에서 `BASE_PATH=/portal`로 띄우고, 같은 cloudflared 이미지의 임시 주소(Quick Tunnel, `trycloudflare.com`)를 거쳐 HTTPS로 확인했습니다(2026-11-10). 화면 200, 쿠키 `Path=/portal; Secure; HttpOnly; SameSite=Lax`, 로그인 200(세션 ID 교체), CSRF 없는 로그아웃 403, CSRF 있는 로그아웃 204, `cloudflared tunnel ready` 성공. 운영 측 토큰과 사내 도메인 연결은 운영 측이 운영 Mac에서 진행합니다.
- 직접 확인하는 방법(토큰 없이, 확인 후 바로 지웁니다. 실행 중에는 임시 주소를 아는 누구나 접속할 수 있으므로 예시 데이터만 있는 개발 PC에서만 쓰고, 실제 데이터가 있는 운영 장비에서는 실행하지 않습니다):

  ```bash
  docker run -d --name cf-quick --network ax-portal cloudflare/cloudflared:2026.10.7 tunnel --no-autoupdate --url http://frontend:8080
  docker logs cf-quick 2>&1 | grep trycloudflare   # 나온 https 주소 + BASE_PATH로 접속
  docker rm -f cf-quick
  ```

### 2.6 운영 측 첫 설치 확인 목록

운영 Mac에 처음 설치한 뒤 아래를 위에서부터 확인합니다. 대체 장비(M5) 리허설에서는 확인했지만 운영 Mac(M1, 8GB)에서는 아직 확인하지 않은 항목들입니다(9절). 결과 칸에 날짜와 결과(정상, 또는 나온 메시지)를 적어 운영 측 인수 기록으로 남깁니다. 프로젝트 기간 중이면 #49에도 남깁니다.

| # | 확인 | 방법 | 정상 | 결과 |
| --- | --- | --- | --- | --- |
| 1 | 설치 후 정상 상태 | `docker compose -f compose.yaml ps` (2.4절). 물어보기를 켰다면(`ASK_NLP_ENABLED=true`) 화면의 물어보기에서 질문 1건 | db, backend, frontend, nlp 모두 `(healthy)`. 질문은 오류(503) 없이 답이 옴. 의도·Q&A를 넣기 전이면 "답 없음"이 정상이고, 넣은 뒤에는 후보가 나옴 | |
| 2 | 메모리 | 예시 데이터 없이 화면을 몇 번 열어 본 뒤 `docker stats --no-stream`. 물어보기를 켰다면(`ASK_NLP_ENABLED=true`) 질문을 몇 개 보낸 뒤 한 번 더 | 각 서비스 사용량이 1.1절 상한보다 낮고, 활동 모니터에서 메모리 압력이 노란색·빨간색이 아님 | |
| 3 | 접속 프록시 | 2.5절 "실행과 확인" | `https://<사내 호스트명><BASE_PATH>/`가 열리고 로그인됨, `cloudflared`까지 `(healthy)` | |
| 4 | 자동 로그인 재부팅 | 3절 설정 후 장비를 재부팅하고, **아무도 로그인하지 않은 채** 약 3분 기다린 뒤 3절 "재부팅 후 확인" | Mac이 스스로 로그인되고 `colima is running`, 모든 서비스 `(healthy)` | |
| 5 | 백업과 복호화 | 4.3절 "백업 확인"의 등록한 날 확인 | `backups/backup.log`에 `백업 완료`, 장비 밖 복사본이 복호화 키로 열려 `PGDMP` 출력 | |
| 6 | 알림 수신 | `DISK_WARN_PERCENT=1 infra/ops/daily.sh` (경고 기준을 1%로 낮춰 한 번만 실행. `.env`는 바꾸지 않음) | 운영 메신저 채널에 "[디스크 경고] …"가 옴(M5 리허설에서 같은 명령으로 Discord 수신 확인) | |
| 7 | 공휴일 자동 갱신 | 운영 측이 발급한 `HOLIDAY_API_KEY`를 넣고 backend를 다시 띄운 뒤(2.3절), `docker compose -f compose.yaml logs backend \| grep "공휴일 갱신"` 그리고 관리자 화면의 공휴일 목록 | 올해부터 2년 뒤까지 `공휴일 갱신 year=… added=…` 줄이 있고 `실패`가 없음, 화면에 올해 공휴일이 보임. 키를 잘못 넣으면 여기서 바로 드러남 | |

- 4번은 FileVault를 끄기로 한 경우에만 합니다(3절). 켜 두기로 했다면 "재부팅 후 바로 로그인하는 절차"를 정해 결과 칸에 적습니다.
- 2번 수치가 상한에 가깝거나 메모리 압력이 높으면 개발 담당에게 `docker stats` 결과를 전달합니다. 상한은 `.env`에서, Colima 메모리는 2.1절대로 조정합니다.

## 3. 재시작 후 자동 복구

- 모든 서비스에 `restart: unless-stopped`가 있어 Docker(Colima)가 다시 뜨면 컨테이너도 다시 뜹니다. `docker compose stop`으로 직접 멈춘 서비스는 다시 뜨지 않습니다.
- 장비 재부팅 후 Colima가 자동으로 뜨게 합니다: `brew services start colima`
- **macOS 자동 로그인을 켭니다**(시스템 설정 > 사용자 및 그룹 > 자동으로 로그인). `brew services`와 매일 백업·운영 관찰(launchd)은 모두 로그인한 사용자 기준으로 돌기 때문에, 자동 로그인이 꺼져 있으면 macOS 업데이트·정전 등으로 재부팅된 뒤 **누군가 로그인하기 전까지 포털, 백업, 알림이 모두 멈춥니다**. 운영 Mac은 자동 로그인으로 둡니다(운영 측 답변 2026-11-19). FileVault가 켜져 있으면 macOS에서 자동 로그인을 쓸 수 없으니, 그때는 재부팅 후 바로 로그인하는 절차를 정해 둡니다.
  - 자동 로그인을 쓰려면 FileVault(디스크 암호화)를 꺼야 합니다. 그러면 장비를 잃어버렸을 때 `data/`(DB·업로드)와 장비 안 `backups/`를 암호 없이 읽을 수 있게 됩니다(장비 밖 복사본은 age로 암호화되어 있어 영향 없음). FileVault를 끌지는 이 위험까지 포함해 운영 측이 결정합니다. 자동 로그인을 쓴다면 화면 잠금(시스템 설정 > 잠금 화면 > 화면 보호기 시작 또는 디스플레이가 꺼진 후 즉시 암호 요구)을 켜고, 장비를 잠긴 공간에 둡니다.
재부팅 후 확인 (로그인한 뒤 약 1분 기다렸다가):

```bash
colima status                               # "colima is running"
docker context ls                           # colima 줄에 * (2.1절)
docker compose -f compose.yaml ps           # 모두 (healthy)
```

- Colima가 뜨지 않았으면 `colima start`로 직접 띄웁니다. 컨테이너는 `up` 없이 다시 뜹니다. 자동 시작이 실패한 이유는 Homebrew 서비스 로그(`/opt/homebrew/var/log/colima.log`)에 남습니다. `docker not found`면 2.1절의 Homebrew `docker` 설치를 확인합니다.
- FileVault가 켜진 Mac은 재부팅 후 누군가 로그인해야 Colima와 포털이 뜹니다(위 자동 로그인 항목).
- M5 리허설(2026-11-22, FileVault 켜짐, 수동 로그인): Colima 자동 시작은 Docker Desktop의 `docker`를 쓰고 있어 `docker not found`로 실패했습니다. `colima start` 22초 뒤 컨테이너는 `up` 없이 약 25초 만에 healthy가 됐습니다. 자동 로그인은 확인하지 못했습니다. 운영 Mac의 재부팅 시험은 운영 측 첫 설치 때 합니다.

## 4. 버전 올리기와 되돌리기 (데이터 보존)

### 4.1 버전 올리기

```bash
# 1) 백업 (매일 자동 백업과 같은 스크립트, 4.3절). 마지막 줄에 만든 파일 이름이 나온다
infra/backup/backup.sh
#    컨테이너를 다시 만들면 이전 컨테이너 로그가 사라지므로 지금까지의 로그도 받아 둔다(4.5절)
infra/ops/daily.sh

# 2) 지금 버전을 적어 둔다 (되돌릴 때 필요)
git rev-parse --short HEAD

# 3) 새 버전 받기
git pull

# 4) 다시 빌드하고 교체. --pull은 베이스 이미지의 최신 보안 수정판까지 받는다
docker compose -f compose.yaml build --pull
docker compose -f compose.yaml up -d
docker compose -f compose.yaml ps
```

- 스키마 변경은 백엔드가 뜰 때 Flyway가 자동으로 적용합니다. 이미 적용된 변경은 다시 돌지 않습니다.
- 과정 외부 키를 시스템 전체에서 고유하게 바꾸는 변경(V7)이 들어 있는 버전으로 올리기 전에, 사업 사이에 같은 외부 키가 없는지 확인합니다. 같은 키가 있으면 마이그레이션이 실패해 백엔드가 뜨지 못합니다(8절). 아래 명령에서 행이 나오면 그 키를 정리한 뒤에 올립니다.

  ```bash
  docker compose -f compose.yaml exec -T db sh -c 'psql -U "$POSTGRES_USER" -d "$POSTGRES_DB" -c "SELECT external_key, count(*) FROM courses GROUP BY external_key HAVING count(*) > 1"'
  ```
- `BACKUP_COPY_DIR`을 설정했다면 백업 스크립트가 장비 밖 폴더로 암호화해 함께 복사합니다(4.3절).
- v0.3.0에서 v0.3.1로 올릴 때:
  - 스키마 변경 V6~V11(가져오기 원문 보관, 외부 키 전체 고유, 알림함, 물어보기 후보 구절·피드백, 문서 판 관리)이 한 번에 적용됩니다. V7 때문에 위의 외부 키 중복 확인을 먼저 합니다.
  - `.env.example`에 새 항목이 생겼습니다. 기존 `.env`에 없는 값은 기본값으로 동작하지만, 아래는 직접 확인해 옮겨 적습니다.
    - `ASK_NLP_ENABLED=true`(물어보기가 NLP를 부름). 예전 `NLP_MANUAL_TRIGGER`는 없어졌으니 지웁니다.
    - `ASK_DIRECT_ANSWERS_ENABLED`, `ASK_ANSWER_THRESHOLD`, `ASK_CANDIDATE_THRESHOLD`, `ASK_PASSAGE_THRESHOLD`, `NLP_READ_TIMEOUT`(물어보기 기준값. 설명은 `.env.example` 주석)
    - `BACKEND_MEM_LIMIT=1g`. 예전 `.env`에 `768m`이 적혀 있으면 그 값이 우선하므로 `1g`로 바꿉니다(1.1절).
  - `diff <(grep -o '^[A-Z_]*=' .env.example | sort) <(grep -o '^[A-Z_]*=' .env | sort)`로 빠진 이름만 확인할 수 있습니다(값은 출력하지 않음).

### 4.2 되돌리기 (최소 복구 명령)

새 버전이 뜨지 않거나 데이터가 잘못됐을 때, 4.1에서 만든 백업으로 되돌립니다. 백업 이후에 들어온 데이터는 사라집니다.

복구하는 동안(로컬 시험 기준 1분 안팎) 포털에 접속할 수 없고, 접속 프록시를 쓰면 사용자에게 Cloudflare 오류 화면이 보입니다. 시작 전에 사용자에게 점검을 공지합니다.

```bash
# 1) 이전 버전 코드로 돌아간다 (4.1의 2번에서 적어 둔 값)
git checkout <이전 버전>
docker compose -f compose.yaml build

# 2) 4.1에서 만든 백업으로 복구한다. 확인 질문에 yes를 입력한다
infra/backup/restore.sh backups/db/portal-<시각>.dump backups/uploads/<시각>
```

- `restore.sh`는 `db`만 켜고 `backend`·`frontend`를 멈춘 뒤 DB를 한 트랜잭션으로 복구합니다. 중간에 실패하면 복구 전 상태로 남습니다. 그다음 업로드 파일을 덮어쓰고(백업 뒤에 새로 올린 파일은 남습니다) 전체를 다시 띄워 healthy까지 기다립니다.
- 업로드 파일을 되돌리지 않으려면 두 번째 인자를 빼면 됩니다.
- 1번 뒤에는 저장소가 특정 버전에 고정된 상태라 `git pull`이 되지 않습니다. 문제를 고친 새 버전으로 다시 올릴 때는 먼저 `git switch <원래 브랜치>`로 돌아갑니다.
- 복구는 반드시 1번(이전 버전 빌드) 뒤에 합니다. 새 버전 코드로 띄우면 백엔드가 복구한 DB에 새 마이그레이션을 다시 적용합니다. 이 스크립트가 들어오기 전(#51 이전) 버전에는 `restore.sh`가 없으므로, 그 버전으로 되돌려야 하면 개발 담당에게 연락합니다.

### 4.3 매일 백업과 장비 밖 복사

`infra/backup/backup.sh` 한 번이 다음을 합니다. 실패하면 0이 아닌 값으로 끝나고 로그에 `오류:` 줄을 남기며, 마감 알림과 같은 채널(`ALERT_WEBHOOK_URL`)로 "[백업 실패] …"를 보냅니다(운영 측 결정 2026-11-19). 설정 오류나 `backups/.lock`이 남아 시작하지 못한 경우도 알립니다. 웹훅이 비어 있으면 로그에만 남깁니다.

| 대상 | 저장 위치 | 방식 |
| --- | --- | --- |
| DB | `backups/db/portal-<시각>.dump` | `pg_dump` 압축 형식. 받은 뒤 `pg_restore --list`로 읽히는지 확인하고 나서야 완성본 이름으로 바꿉니다 |
| 업로드 파일 | `backups/uploads/<시각>/` | `rsync --link-dest` 스냅숏. 전날과 같은 파일은 하드링크라 날마다 전체를 복사하지 않습니다 |
| 보관 정리 | 위 두 곳과 장비 밖 | `BACKUP_KEEP_DAYS`(기본 14일)가 지난 것을 지웁니다. 장비 밖 업로드만 `BACKUP_COPY_UPLOAD_KEEP_DAYS`(비우면 `BACKUP_KEEP_DAYS`와 같음)를 따릅니다. 새 백업이 성공한 뒤에만 지웁니다 |
| 장비 밖 복사 | `BACKUP_COPY_DIR/db/portal-<시각>.dump.age`, `BACKUP_COPY_DIR/uploads/uploads-<시각>.tar.age` | age 공개키(`BACKUP_AGE_RECIPIENT`)로 암호화합니다. 업로드 파일은 그날 스냅숏 전체를 tar 하나로 묶습니다 |
| 월 보관 (선택) | `BACKUP_COPY_DIR/monthly/` | `BACKUP_KEEP_MONTHS`가 1 이상이면 매달 첫 백업을 따로 두고 그 개월 수만큼 보관합니다. 기본 0(안 함). 운영은 6개월(`BACKUP_KEEP_MONTHS=6`) |

- 보관 기간과 장비 밖 저장소는 운영 측 답변(2026-11-10, 2026-11-11, 2026-11-19)을 따릅니다. 운영 값은 장비 안 14일, 장비 밖 DB 14일·업로드 7일, 월 보관 6개월이고 `.env.example`에 그대로 적혀 있습니다. `BACKUP_COPY_DIR`은 운영 관리자만 멤버인 Google 공유 드라이브를 운영 Mac에 동기화한 폴더입니다. 운영 Mac의 Google Drive는 스트리밍 방식이라 폴더가 `~/Library/CloudStorage/GoogleDrive-<계정>/` 아래에 있습니다. 공유 드라이브 폴더 이름은 언어 설정에 따라 다르게 보일 수 있으므로, 터미널에서 그 폴더로 `cd`한 뒤 `pwd`로 나온 절대 경로를 `.env`에 적습니다(`~`는 쓰지 않습니다). 접근 권한은 운영 측이 공유 드라이브 멤버로 관리하고, 담당자가 바뀌면 멤버에서 빼서 회수합니다.
- `BACKUP_COPY_DIR`을 비워 두면 장비 밖 복사를 건너뛰고 경고만 남깁니다. 값을 넣었는데 폴더가 없거나(Drive 연결 끊김) `BACKUP_AGE_RECIPIENT`가 비어 있으면 장비 밖에 아무것도 쓰지 않고 실패로 끝납니다(사용자 정보가 평문으로 올라가지 않게). 이때도 장비 안 백업은 만들어집니다.
- 장비 안 `backups/`는 암호화하지 않습니다. 원본 DB와 같은 디스크에 있어 암호화로 지키는 것이 거의 없고, 4.2절 되돌리기를 장비 밖 키 없이 할 수 있게 하기 위해서입니다.
- 장비 밖 업로드 백업은 날마다 전체를 올리므로 장비 밖 용량은 대략 "업로드 전체 크기 × (업로드 보관 일수 + 월 보관 개월 수)"입니다. 운영 값(7일, 6개월)과 연 10GB 추정이면 1년 뒤 약 130GB이고, DB 백업은 1GB 미만입니다. 업로드가 크게 늘면 개발 담당에게 알립니다.
- 백업과 복구는 `backups/.lock`으로 동시에 돌지 않습니다. 스크립트가 강제 종료되어 이 폴더가 남았다면, 다른 백업·복구가 없는 것을 확인하고 `rmdir backups/.lock`으로 지웁니다.
- 백업에는 사용자 정보가 들어 있습니다. 화면에서 지운 데이터와 파일도 장비 안과 장비 밖 백업에 보관 기간(기본 14일) 동안 남고, 월 보관을 켜면 월 보관본에는 그 개월 수만큼 남습니다.

**암호화 키 준비 (운영 측, 처음 한 번)**: 장비에는 공개키만 두고, 복호화 키는 장비 밖에 보관합니다.

```bash
brew install age                       # Ubuntu: sudo apt install age
age-keygen -o portal-backup-key.txt    # 복호화 키 파일을 만든다. 화면의 "Public key: age1..." 값이 공개키다
```

- 공개키(`age1...`)를 `.env`의 `BACKUP_AGE_RECIPIENT`에 넣습니다. 공개키는 비밀값이 아니지만 다른 설정과 같이 `.env`에만 둡니다.
- `portal-backup-key.txt`(복호화 키)는 아래 "백업 확인"의 등록한 날 확인을 마친 뒤 운영 측 보관 위치로 옮기고, 장비와 공유 드라이브에서는 지웁니다. **이 키를 잃으면 장비 밖 백업을 열 수 없습니다.**
- 복호화 키의 보관 위치와 벌 수는 운영 측이 정하고 운영 측 인수 문서에 적습니다(운영 측 답변 2026-11-11: 장비 밖 보관). 이 저장소에는 적지 않습니다. 한 벌만 두면 그 키를 잃을 때 장비 밖 백업 전체를 열 수 없으므로 두 곳 이상을 권장합니다.

**Mac 자동 실행 (launchd)**: 아래를 `~/Library/LaunchAgents/com.axportal.backup.plist`로 저장합니다. `<저장소 경로>`는 실제 절대 경로로 바꿉니다. 매일 02:30에 실행합니다(공휴일 갱신 04:00과 겹치지 않게). Mac이 잠자기 중이었으면 깨어날 때 실행하고, 꺼져 있던 날은 건너뜁니다(launchd 동작, 공식 문서 확인 필요).

```xml
<?xml version="1.0" encoding="UTF-8"?>
<!DOCTYPE plist PUBLIC "-//Apple//DTD PLIST 1.0//EN" "http://www.apple.com/DTDs/PropertyList-1.0.dtd">
<plist version="1.0">
<dict>
  <key>Label</key><string>com.axportal.backup</string>
  <key>ProgramArguments</key><array><string><저장소 경로>/infra/backup/backup.sh</string></array>
  <key>StartCalendarInterval</key><dict><key>Hour</key><integer>2</integer><key>Minute</key><integer>30</integer></dict>
  <!-- launchd는 PATH가 짧아 Homebrew로 설치한 docker를 찾지 못한다 -->
  <key>EnvironmentVariables</key><dict><key>PATH</key><string>/opt/homebrew/bin:/usr/local/bin:/usr/bin:/bin</string></dict>
  <key>StandardOutPath</key><string><저장소 경로>/backups/backup.log</string>
  <key>StandardErrorPath</key><string><저장소 경로>/backups/backup.log</string>
</dict>
</plist>
```

```bash
launchctl bootstrap gui/$(id -u) ~/Library/LaunchAgents/com.axportal.backup.plist   # 등록
launchctl kickstart gui/$(id -u)/com.axportal.backup                                # 지금 한 번 실행해 확인
tail -n 20 backups/backup.log                                                        # "백업 완료" 줄 확인
```

- plist를 고친 뒤 다시 등록할 때는 먼저 해제합니다: `launchctl bootout gui/$(id -u)/com.axportal.backup`. 이미 등록된 작업을 다시 `bootstrap`하면 `Bootstrap failed: 5: Input/output error`가 납니다(이미 등록돼 있다는 뜻이라 동작에는 문제가 없습니다).
- `backups/backup.log`는 launchd로 돌 때만 생깁니다. `infra/backup/backup.sh`를 터미널에서 직접 돌리면 결과는 화면에만 나옵니다.

- 저장소는 `~/Documents`나 `~/Desktop`이 아닌 곳(예: `~/ax-portal`)에 둡니다. macOS 개인정보 보호 설정 때문에 launchd에서 실행한 스크립트가 이 폴더들과 Google Drive 폴더를 읽지 못할 수 있습니다. `Operation not permitted`가 나오면 시스템 설정의 전체 디스크 접근 권한을 확인합니다(공식 문서 확인 필요).
- Linux는 cron 한 줄로 같습니다: `30 2 * * * cd <저장소 경로> && infra/backup/backup.sh >> backups/backup.log 2>&1`

**백업 확인 (운영 담당)**: 스크립트가 실패하면 메신저로 알림이 옵니다. 다만 장비가 꺼져 있거나 로그인되지 않아(3절) launchd가 아예 돌지 않은 날은 알림도 없으므로, 아래 주 1회 확인은 그대로 합니다.

- 등록한 날: 위 `kickstart`로 한 번 돌려 `백업 완료` 줄과 `BACKUP_COPY_DIR`에 새 덤프가 생긴 것을 확인하고, 복호화 키로 열리는지 확인합니다: `age -d -i portal-backup-key.txt "<BACKUP_COPY_DIR>/db/portal-<시각>.dump.age" | head -c 5`가 `PGDMP`를 출력하면 정상입니다.
- 그 뒤 주 1회: 아래로 최근 날짜의 `백업 완료`가 있는지, `오류:` 줄이 없는지 확인합니다. 문제가 있으면 개발 담당에게 로그를 전달합니다.

```bash
grep -E "백업 완료|오류:" backups/backup.log | tail -n 7
```

### 4.4 빈 장비 복구와 장비 이전

장비가 고장 났거나 다른 장비로 옮길 때, 장비 밖 복사본(`BACKUP_COPY_DIR`)으로 새 장비에 포털을 되살립니다.

```bash
# 1) 새 장비에 2.1~2.2절대로 설치한다(clone, .env). 아직 up 하지 않는다
#    .env는 기존 장비 값을 그대로 옮긴다(비밀번호가 달라도 복구는 되지만, 키·토큰을 다시 받지 않아도 된다)

# 2) 복호화 키 파일을 잠시 장비로 가져와, 장비 밖 복사본의 가장 최근 덤프·업로드 백업(같은 시각)으로 복구한다
#    스크립트가 복호화한 뒤 복구한다. db가 없으면 새로 만들어 복구한다
#    덤프와 업로드는 둘 다 장비 밖(.age)의 같은 시각 파일을 쓴다. 장비 안 평문 덤프와 섞으면 키 오류를 DB 복구가 끝난 뒤에야 알게 된다
infra/backup/restore.sh -k <복호화 키 파일> "<BACKUP_COPY_DIR>/db/portal-<시각>.dump.age" "<BACKUP_COPY_DIR>/uploads/uploads-<시각>.tar.age"
rm <복호화 키 파일>   # 복구가 끝나면 장비에서 지운다

# 3) 접속 프록시를 쓰면 함께 띄운다 (2.5절)
docker compose -f compose.yaml -f compose.proxy.yaml up -d
```

- 기존 장비를 계속 쓸 수 있다면 사용자에게 점검을 공지하고, 이전 직전에 `infra/backup/backup.sh`를 한 번 더 돌려 최신 백업을 만들고, 기존 장비의 포털을 멈춘 뒤 옮깁니다(`docker compose -f compose.yaml down`. `-v`는 붙이지 않습니다).
- 새 장비에 `age`를 설치하고(4.3절 암호화 키 준비의 `brew install age`. 키는 새로 만들지 않고 기존 공개키를 그대로 씁니다), 매일 백업(4.3절)을 다시 등록합니다. 기존 장비의 launchd 등록은 `launchctl bootout gui/$(id -u)/com.axportal.backup`으로 해제합니다.
- 확인 상태(2026-11-11, 로컬 Windows + Docker Desktop, 스크립트는 Linux 컨테이너(alpine, GNU 도구)에서 실행):
  - 백업: 예시 데이터 DB(덤프 120KB)와 시험 파일 2개를 백업하는 데 1초. 두 번째 백업의 업로드 파일이 첫 번째와 같은 inode(하드링크). 15일 지난 덤프·스냅숏이 장비 안과 장비 밖 폴더에서 지워짐. 장비 밖 폴더가 없으면, 보관 일수가 0이면, 잠금이 남아 있으면 각각 실패(종료 코드 1).
  - 빈 장비 복구: 새로 clone한 폴더(`data/` 없음, `.env`는 다른 비밀번호)에서 장비 밖 복사본(암호화를 넣기 전 평문 형식)으로 `restore.sh`를 실행해 세 서비스 healthy까지 **44초**(이미지 빌드 19초 별도). 33개 테이블의 행 수와 업로드 파일 sha256이 원본과 같고, Flyway는 "up to date"로 마이그레이션을 다시 적용하지 않음.
  - 기존 장비 복구(4.2절 경우): 35초, 행 수 일치. 확인 질문에 yes가 아니면 아무것도 바꾸지 않고 끝남.
  - 암호화(age 1.2.1): 장비 밖 파일이 age 형식이고 평문 덤프 문자열이 없음. 복호화한 덤프의 sha256이 장비 안 덤프와 같음. 장비 밖 암호화 백업으로 기존 장비 복구 43초, 33개 테이블 행 수 일치, 지운 업로드 파일이 복원되어 sha256 일치. `-k`가 없거나 틀린 키면 서비스를 멈추기 전에 실패(종료 코드 1). 공개키 없이 `BACKUP_COPY_DIR`만 있으면 장비 밖에 쓰지 않고 실패. 15일 지난 장비 밖 파일과 200일 지난 월 보관본(6개월 설정)이 지워지고, 같은 달 두 번째 백업은 월 보관본을 늘리지 않음.
  - M5 리허설(2026-11-22, macOS 기본 `rsync`·`tar`, Homebrew `age`, 장비 밖 폴더는 로컬 폴더): 백업 1.5초(DB 덤프 132KB), 장비 밖 암호화 복사와 월 보관본 생성, 복호화 결과 `PGDMP` 확인. launchd 백업·운영 관찰 모두 `bootstrap`·`kickstart` 성공(종료 코드 0, 저장소는 홈 폴더 아래). 보관 정리는 15일 지난 DB 백업과 8일 지난 업로드 백업만 지우고 8일 지난 DB 백업은 남김. 빈 장비 복구 **44초**(이미지 캐시가 있는 상태. 빈 장비는 첫 빌드 시간(2.4절)이 더해집니다), 행 수(users·courses·tasks·documents)와 업로드 파일 해시 일치.
  - 확인하지 못한 것: Google 공유 드라이브 폴더 권한(운영 측 진행)과 실제 규모 데이터의 백업·복구 시간.

### 4.5 운영 관찰 (로그 보관·디스크 경고)

로그는 두 겹으로 다룹니다.

| 층 | 방식 | 지키는 것 |
| --- | --- | --- |
| 컨테이너 로그 상한 | 모든 서비스에 json-file `max-size`(`LOG_MAX_SIZE`, 기본 `20m`)·`max-file`(`LOG_MAX_FILE`, 기본 `5`) | Colima VM 디스크. 서비스당 최대 100MB, 5개 서비스(접속 프록시 포함)면 최대 약 500MB |
| 날짜별 보관 | `infra/ops/daily.sh`가 매일 지난 실행 이후의 로그를 `logs/<날짜>/<서비스>.log.gz`로 저장하고 `LOG_KEEP_DAYS`(기본 14)가 지난 폴더를 지움 | 보관 기간 14일 |

- json-file 상한은 용량 기준이라 기간을 보장하지 않습니다. 하루 로그가 상한(서비스당 100MB)을 넘으면 그날 앞부분은 날짜별 보관본에 들어가기 전에 밀려납니다. 로컬 실측은 컨테이너를 다시 띄운 뒤 약 40분 동안 서비스 4개 합계가 압축 후 약 6KB였습니다(개발 환경, 사용자 1명). 사용자 30명 규모에서 하루치는 리허설(#49)과 시범 운영 때 다시 잽니다.
- 컨테이너를 다시 만들면(버전 올리기, 설정 변경 후 `up -d`) 이전 컨테이너의 로그는 Docker가 함께 지웁니다. 그래서 4.1절 버전 올리기 1단계에서 이 스크립트를 먼저 돌립니다.
- 보관 구간은 지난 실행 시각부터 지금까지입니다. 장비가 꺼져 있던 날이 있어도 다음 실행이 이어 받습니다. 실행 시각은 `logs/.last-run`에 Unix 초로 남습니다.
- 확인: `gzip -dc logs/<날짜>/backend.log.gz | tail`
- 스크립트가 도는 중에 장비가 꺼지면 `logs/.lock`이 남아 다음 실행부터 "logs/.lock이 있습니다"로 실패합니다. 다른 실행이 없는 것을 확인(`ps aux | grep daily.sh`)하고 `rmdir logs/.lock`으로 지웁니다. 지난 실행 시각부터 이어 받으므로 그사이 로그도 다음 실행에 들어옵니다(json-file 상한을 넘겨 밀려난 부분은 제외).
- 로그는 개인정보로 다룹니다. 애플리케이션이 이름·이메일을 직접 찍지는 않지만, 처리하지 못한 예외의 메시지(DB 제약 위반 등)에 입력값이 섞일 수 있습니다. `logs/`는 `LOG_KEEP_DAYS`가 지나면 지워지고, 백업(4.3절)에는 들어가지 않습니다.

디스크 경고는 같은 스크립트가 두 곳을 봅니다. 하나라도 `DISK_WARN_PERCENT`(기본 80) 이상이면 마감 알림과 같은 채널(`ALERT_WEBHOOK_URL`, `ALERT_WEBHOOK_FORMAT`)로 "[디스크 경고] …"를 보냅니다. 웹훅이 비어 있으면 스크립트 로그에만 남깁니다.

| 대상 | 무엇이 쌓이나 | 확인 명령 |
| --- | --- | --- |
| 장비(Mac) 디스크 | `data/`(DB·업로드), `backups/`, `logs/`. 운영 Mac의 Google Drive는 스트리밍 방식이라 장비 밖 백업은 올리기 전 임시 캐시만 차지합니다 | `df -h .` |
| Colima VM 디스크 | 이미지, 컨테이너 로그, 빌드 캐시 | `docker compose -f compose.yaml exec db df -h /` |

경고를 받았을 때 (위에서부터 안전한 순서):

1. 무엇이 큰지 봅니다: `du -sh data/* backups/* logs/`, `docker system df`
2. VM 디스크면 쓰지 않는 이미지와 빌드 캐시를 지웁니다: `docker image prune -f`, `docker builder prune -f`. 실행 중인 컨테이너의 이미지와 데이터(bind mount)는 지우지 않습니다. `docker system prune -a`나 `docker volume prune`은 쓰지 않습니다. 빌드 캐시는 첫 설치만으로 약 6.8GB였습니다(M5 리허설). 지우면 다음 빌드(4.1절, 5절)가 처음처럼 오래 걸릴 뿐 실행에는 영향이 없습니다.
3. 장비 디스크면 `BACKUP_KEEP_DAYS`, `LOG_KEEP_DAYS`를 줄이거나 장비 밖 업로드 백업 크기(4.3절)를 개발 담당과 상의합니다. `data/`는 직접 지우지 않습니다.

**Mac 자동 실행 (launchd)**: 아래를 `~/Library/LaunchAgents/com.axportal.ops.plist`로 저장합니다. 매일 03:30(백업 02:30 다음, 공휴일 갱신 04:00 전)에 실행합니다.

```xml
<?xml version="1.0" encoding="UTF-8"?>
<!DOCTYPE plist PUBLIC "-//Apple//DTD PLIST 1.0//EN" "http://www.apple.com/DTDs/PropertyList-1.0.dtd">
<plist version="1.0">
<dict>
  <key>Label</key><string>com.axportal.ops</string>
  <key>ProgramArguments</key><array><string><저장소 경로>/infra/ops/daily.sh</string></array>
  <key>StartCalendarInterval</key><dict><key>Hour</key><integer>3</integer><key>Minute</key><integer>30</integer></dict>
  <!-- launchd는 PATH가 짧아 Homebrew로 설치한 docker를 찾지 못한다 -->
  <key>EnvironmentVariables</key><dict><key>PATH</key><string>/opt/homebrew/bin:/usr/local/bin:/usr/bin:/bin</string></dict>
  <key>StandardOutPath</key><string><저장소 경로>/logs/ops.log</string>
  <key>StandardErrorPath</key><string><저장소 경로>/logs/ops.log</string>
</dict>
</plist>
```

```bash
mkdir -p logs                                                                   # launchd가 로그 파일을 만들 폴더
launchctl bootstrap gui/$(id -u) ~/Library/LaunchAgents/com.axportal.ops.plist  # 등록
launchctl kickstart gui/$(id -u)/com.axportal.ops                               # 지금 한 번 실행해 확인
tail -n 5 logs/ops.log                                                          # "디스크 사용량"과 "완료" 줄 확인
```

- Linux는 cron 한 줄로 같습니다: `30 3 * * * cd <저장소 경로> && infra/ops/daily.sh >> logs/ops.log 2>&1`
- 다시 등록할 때는 4.3절과 같이 `launchctl bootout gui/$(id -u)/com.axportal.ops`를 먼저 합니다.
- 실패하면 0이 아닌 값으로 끝나고 `오류:` 줄을 남깁니다. 주 1회 백업 확인 때 함께 봅니다: `grep -E "완료|오류:" logs/ops.log | tail -n 7`
- M5 리허설: `db`를 멈춘 상태에서도 로그는 받고 "Colima VM 디스크 사용량을 읽지 못했습니다"를 남긴 뒤 종료 코드 1로 끝났습니다. 디스크 경고·백업 실패·공휴일 갱신 실패 알림 세 가지가 모두 Discord로 왔습니다.

## 5. 보안 수정 반영

OS 패키지와 베이스 이미지의 보안 수정은 **이미지를 다시 빌드해서** 반영합니다.

- 백엔드(#44)와 프론트(#59) 실행 이미지는 빌드할 때 OS 보안 수정판을 받습니다. 같은 코드라도 빌드 날짜에 따라 패키지 버전이 달라질 수 있습니다.
- Docker는 바뀌지 않은 빌드 단계를 캐시에서 다시 씁니다. 베이스 이미지가 그대로면 보안 수정판을 받는 단계도 캐시를 써서 `--pull`만으로는 새 수정판이 들어가지 않으므로, 보안 수정을 반영할 때는 `--no-cache`를 붙입니다.
- 운영 담당은 아래 명령을 주기적으로(예: 월 1회, 또는 개발 담당이 요청할 때) 실행합니다. 캐시 없이 빌드하므로 평소보다 몇 분 더 걸립니다.

```bash
docker compose -f compose.yaml build --pull --no-cache
docker compose -f compose.yaml up -d
```
- CI에서 다른 잡은 통과했는데 `image` 잡의 Trivy(이미지 취약점 검사 도구) 단계만 실패하면, 코드가 아니라 새로 공개된 취약점일 가능성이 큽니다. 개발 담당에게 알립니다.

## 6. 예시 데이터 (시연·개발용)

> **운영 장비에서는 넣지 않습니다.** 예시 계정과 조직이 실제 데이터와 섞입니다. 잘못 넣었다면 아래 지우기 명령으로 걷어냅니다.

시연·개발 환경에서만, 백엔드가 한 번 떠서 스키마가 만들어진 뒤에 넣습니다. 장비에 `psql`이 없어도 되고(DB 컨테이너 안의 `psql`을 `docker compose exec`로 씁니다), 저장소 어디서든 실행할 수 있습니다. Windows는 Git Bash에서 실행합니다.

```bash
seed/load.sh
```

- 성공하면 몇 초 안에 마지막 줄에 `시드 적재 완료.`가 나옵니다. 사업 2, 사용자 21, 과정 20, 할 일 480, 문서 9건(파일 8 + 링크 1)이 들어갑니다(2026-11-23, 빈 DB에서 약 5초).
- `중단: businesses 에 이미 …건이 있습니다`가 나오면 이미 데이터가 있는 DB라서 아무것도 넣지 않은 것입니다. 시드를 다시 넣으려면 아래 "지우기" 뒤에 다시 실행합니다.
- `중단: backend 컨테이너에 접속할 수 없습니다`가 나오면 `docker compose -f compose.yaml ps`로 `db`와 `backend`가 `(healthy)`인지 보고, 아니면 2.4절대로 띄운 뒤 다시 실행합니다.
- `db`와 `backend`가 떠 있어야 합니다. 스크립트는 빈 DB인지 확인하고, 문서 PDF를 백엔드 컨테이너의 업로드 폴더(`seed/BIZ1`, `seed/BIZ2`)에 넣은 뒤, `seed/dev-seed.sql`을 넣습니다.
- PDF는 백엔드 컨테이너 안에서 백엔드 사용자(UID 10001) 권한으로 씁니다. 2.2절대로 `data/uploads`를 `10001` 소유로 바꾼 장비에서도 권한 오류가 나지 않습니다.
- `psql < seed/dev-seed.sql`로 SQL만 넣으면 PDF가 복사되지 않아 문서 9건 중 파일 8건이 없는 파일을 가리킵니다. 미리보기·다운로드와 NLP 색인이 실패하므로 SQL만 따로 넣지 않습니다.
- 시드는 빈 DB 기준입니다. 이미 들어간 상태에서 다시 넣으면 이유를 알리고 아무것도 바꾸지 않습니다.

예시 데이터만 지우기:

```bash
docker compose -f compose.yaml exec -T db sh -c 'psql -v ON_ERROR_STOP=1 -U "$POSTGRES_USER" -d "$POSTGRES_DB"' \
  < seed/dev-seed-clear.sql
# 위 명령이 성공한 뒤에 업로드 폴더의 시드 PDF를 지운다 (SQL이 실패하면 지우지 않는다)
docker compose -f compose.yaml exec -T backend sh -c 'rm -rf "${UPLOAD_DIR:?}/seed"'
```

- 시드가 넣은 행만 지웁니다. 사업·조직 단위·영역·문서 종류는 코드와 이름이 시드와 둘 다 같을 때, 사용자는 시드의 예시 이메일일 때만 지웁니다. 과정·할 일 템플릿·Q&A·의도는 사업과 키와 이름이 시드와 모두 같을 때만 지우고, 문서는 시드 제목이면서 저장 경로가 `seed/` 아래이거나 시드 링크일 때만 지웁니다. 질문 기록은 시드가 만든 것만, 공휴일과 설정은 값이 시드와 모두 같은 행만 지웁니다. 이름을 실제 값으로 바꾼 행은 실제 데이터로 보고 남깁니다.
- 예시 사용자에게 딸린 가입 신청·역할·담당 영역과, 예시 과정에 딸린 할 일·처리 이력·알림도 함께 지웁니다. 예시 과정에 시연 중 쌓은 기록도 같이 지워집니다.
- 시연 중에 만든 과정·문서·감사 로그 등 예시가 아닌 데이터가 예시 데이터를 가리키고 있으면 **아무것도 지우지 않고 실패합니다**(한 트랜잭션, 외래키 오류로 어느 표가 막았는지 나옵니다). 이런 환경은 아래처럼 처음 상태로 되돌립니다.
- 넣기 → 지우기 → 넣기를 반복할 수 있습니다. 2026-11-23에 빈 DB에서 넣기·지우기를 두 번 반복해 지운 뒤 모든 표(Flyway 기록 제외)가 0행, 시드 PDF 0개이고, 다시 넣으면 매번 같은 건수인 것을 확인했습니다.

시연·UT 환경을 처음 상태로 되돌리기 (**운영 장비에서는 하지 않습니다**):

시연·UT 중에 만든 기록까지 모두 걷어 내야 할 때는 DB와 업로드 폴더를 비운 뒤 시드를 다시 넣습니다. 운영 장비에는 시드를 넣지 않으므로 이 방법은 시연·UT 환경에만 씁니다.

```bash
docker compose down                                  # 모든 서비스를 멈춘다
ts=$(date +%Y%m%d-%H%M%S)
mv data/postgres "data/postgres.bak-$ts"             # 바로 지우지 않고 옮겨 둔다(되돌릴 수 있게)
mv data/uploads "data/uploads.bak-$ts"
mkdir -p data/uploads && sudo chown 10001:10001 data/uploads   # 2.2절과 같은 권한(Mac·Linux. Windows Docker Desktop은 생략)
docker compose up -d                                 # 빈 DB로 뜨고 backend가 마이그레이션을 적용한다
```

- backend가 healthy가 된 뒤 위 "넣기" 명령으로 시드를 넣습니다.
- 되돌리기: `docker compose down` 후 옮겨 둔 두 폴더를 `data/postgres`, `data/uploads`로 이름을 되돌리고 `docker compose up -d`.
- 확인이 끝나면 `.bak-*` 폴더를 지웁니다. 시연·UT 중에 입력한 이름·이메일 같은 개인정보가 남아 있을 수 있습니다.

## 7. (개발자용) 테스트 실행

운영 담당은 건너뛰어도 됩니다.

**전체 테스트(백엔드·프론트·NLP, 운영 측 공통 테스트 세트 포함)는 한 명령입니다.** Docker만 있으면 되고 개발 스택·DB를 건드리지 않습니다([README 테스트 절](../README.md#테스트)).

```bash
infra/test/run-all.sh
```

아래는 백엔드만 로컬 JDK로 돌릴 때입니다. 전체 백엔드 테스트는 PostgreSQL(pgvector)이 필요합니다.

```bash
docker compose up -d db                  # 로컬 override로 127.0.0.1:5432가 열린다
# 테스트 전용 DB. 처음 한 번만 만든다(테스트는 TRUNCATE를 쓰므로 개발 DB와 분리). 이미 있으면 오류만 나고 넘어간다
docker compose exec db sh -c 'psql -U "$POSTGRES_USER" -d "$POSTGRES_DB" -c "CREATE DATABASE portal_test"'
set -a; . ./.env; set +a                 # POSTGRES_PASSWORD 등을 셸에 내보낸다
cd backend && ./gradlew test
```

로컬에 JDK 21이 없으면 `infra/test/run-all.sh backend`로 컨테이너에서 돌립니다(일회용 테스트 DB를 따로 띄움). Windows Git Bash에서도 그대로 됩니다.

프론트만: `cd frontend && npm test && npm run build` (CI와 같은 명령) 또는 `infra/test/run-all.sh frontend`

### 7.1 성능 측정 (대용량 예시 데이터와 부하 스크립트)

명세의 성능 기준(과정 300개, 할 일 2만 건에서 주요 API 응답 95%가 0.5초 이하)을 재는 방법입니다. **측정 전용 환경에서만 합니다.** 시연·운영 DB에 넣으면 목록과 다음 날 마감 알림에 이 데이터가 섞입니다. 측정 전용 환경은 다른 장비이거나, 같은 장비라면 운영 스택을 내린(`docker compose stop`) 상태여야 합니다. 운영 스택을 띄운 채 다른 폴더에서 한 벌을 더 띄우면 두 벌의 `backend`가 서로의 `db`에 번갈아 붙어 측정 데이터가 운영 DB에 들어갈 수 있습니다(8절).

```bash
seed/load.sh                     # 예시 시드(사업·사용자·과정 20개)가 먼저 있어야 한다
infra/perf/data.sh load          # 과정 300개, 할 일 21,600건 추가(외부 키 PERF-로 시작, 몇 초)
infra/perf/load.sh               # 주요 API 5개를 각 200회, 동시 10개로 호출하고 95% 응답을 표로 출력
infra/perf/data.sh clear         # PERF- 과정과 딸린 행만 지운다. 예시 시드를 지우기 전에 먼저 실행
```

- `data.sh load`는 그때 DB에 있는 과정(`PERF-` 제외, 예시 시드만 있으면 20개)을 15벌 복제합니다. 날짜는 벌마다 7일씩 밀어 요일(주말 당김 결과)이 그대로 맞고, 할 일은 과정마다 시드의 3배(템플릿 할 일 1벌 + 일회성 할 일 2벌)입니다. 제목·담당자·완료 상태는 시드 행을 복사합니다.
- `load.sh`는 화면과 같은 경로(frontend → backend)로 부르고, 데모 로그인 계정(`user01`, `lead01`, `admin01`)을 씁니다. 주소를 바꾸려면 `infra/perf/load.sh https://<호스트><BASE_PATH>`, 횟수·동시 수는 `PERF_REQUESTS`, `PERF_CONCURRENCY`로 바꿉니다. 하나라도 기준을 넘거나 200이 아닌 응답이 있으면 종료 코드 1입니다.
- 측정 결과(2026-11-26, 로컬 Windows x86_64 Docker, dev `ed15497`, 메모리 상한 기본값, 할 일 전체 22,080건, 각 200회):

  | API | 동시 10개 95% | 동시 20개 95% | 최대 |
  | --- | --- | --- | --- |
  | 내 할 일 목록 (`user01`, 할 일 1,380건 중 20건) | 0.032초 | 0.019초 | 0.050초 |
  | 담당자 홈 | 0.015초 | 0.012초 | 0.031초 |
  | 할 일 상세 | 0.013초 | 0.010초 | 0.031초 |
  | 리더 홈 (`lead01`) | 0.099초 | 0.073초 | 0.159초 |
  | 과정 목록 (`admin01`, 과정 176개 중 20개) | 0.008초 | 0.007초 | 0.032초 |

  모든 요청이 200이었고 5개 모두 0.5초 기준을 통과했습니다. 측정 직후 backend 메모리는 684MiB(상한 1GiB)였습니다.
- 측정 결과(2026-11-26, 시연 장비 M5 Mac arm64·Colima, dev `3b0766c`, 동시 10개·각 200회): 시연 중 과정 6개를 더 등록한 상태라 과정 390개, 복제 할 일 29,295건이었습니다.

  | API | 평균 | 95% | 최대 |
  | --- | --- | --- | --- |
  | 내 할 일 목록 | 0.034초 | 0.053초 | 0.083초 |
  | 담당자 홈 | 0.052초 | 0.075초 | 0.136초 |
  | 할 일 상세 | 0.009초 | 0.014초 | 0.024초 |
  | 리더 홈 | 0.251초 | 0.360초 | 0.431초 |
  | 과정 목록(관리자) | 0.011초 | 0.018초 | 0.025초 |

  실패는 0건이고 5개 모두 0.5초 기준을 통과했습니다. 리더 홈이 가장 느려(95% 0.36초) 데이터가 더 늘면 먼저 볼 API입니다. 이 측정은 `load.sh`의 macOS 종료 문제를 고치기 전이라 `set -euo pipefail`을 `set -eu`로 바꿔 실행했습니다.
- 한계: 운영 장비(M1, 8GB)가 아닌 개발 PC와 시연 장비(M5) 값이고, 요청을 보내는 쪽도 같은 장비입니다. Windows Git Bash는 프로세스를 띄우는 비용이 커서 실제 동시 수가 설정보다 낮을 수 있습니다. 운영 측은 첫 설치 뒤 측정 전용 DB에서 같은 명령으로 다시 잽니다.

## 8. 문제 해결

| 증상 | 원인 | 해결 |
| --- | --- | --- |
| `POSTGRES_PASSWORD를 .env에 설정하세요` | 필수값 없음 | `.env`에 값을 채웁니다. |
| `backend`가 계속 starting | DB 연결 실패 또는 마이그레이션 오류 | `docker compose -f compose.yaml logs backend`에서 Flyway·연결 오류를 확인합니다. |
| 로그인 화면이 동작하지 않음 | `AUTH_MODE`가 `google`(데모 로그인 차단) | 2.2절 주의를 확인합니다. |
| `backend`가 재시작을 반복 | `AUTH_MODE` 값 오류 | `logs backend`에서 `AUTH_MODE는 demo 또는 google이어야 합니다`를 확인하고 `.env`를 고칩니다. |
| Linux에서 업로드 실패(권한) | 업로드 폴더 소유자가 UID 10001이 아님 | 2.2절의 `chown` 명령을 실행합니다. |
| 경로를 바꿨는데 화면이 안 바뀜 | `BASE_PATH`는 빌드 시 고정 | `up -d --build`로 다시 빌드합니다. |
| Windows에서 포트를 열 수 없음 | Windows가 예약한 포트 범위 | `netsh interface ipv4 show excludedportrange protocol=tcp`로 확인하고 `.env`의 `*_PORT`를 범위 밖 값으로 바꿉니다. |
| 같은 장비에서 두 벌을 띄우면 서로 엉킴(로그인이 자꾸 풀리고, 데이터가 다른 벌의 DB에 써짐) | 네트워크 이름이 `ax-portal`로 고정(운영 측 서비스를 붙이기 위함)이라 두 벌이 같은 네트워크와 서비스 이름(`db`·`backend`·`nlp`)을 함께 씀. Docker DNS가 같은 이름의 컨테이너 두 개에 번갈아 연결함(2026-11-26 확인: 한 벌의 nginx가 두 `backend`로 요청을 나눠 보내 세션이 끊기고, `backend` 한 개가 두 `db`에 연결됨) | 한 장비에는 한 벌만 띄웁니다. 성능 측정·복구 시험용으로 한 벌을 더 띄워야 하면 먼저 운영 스택을 `docker compose stop`으로 내립니다. 확인: `docker exec <backend 컨테이너> getent ahosts db`에 주소가 하나만 나와야 합니다. |
| `cloudflared`가 계속 unhealthy | `CLOUDFLARE_TUNNEL_TOKEN`이 틀림, 또는 장비에서 Cloudflare로 나가는 연결이 막힘 | `docker compose -f compose.yaml -f compose.proxy.yaml logs cloudflared`에서 인증·연결 오류를 확인합니다. |
| 사용자에게 포털 대신 Cloudflare 오류 화면이 보임 | 터널이 끊김(`cloudflared` 중지, 장비·Colima 꺼짐, 나가는 연결 막힘), 또는 터널은 붙었지만 `frontend`가 응답하지 않음 | `docker compose -f compose.yaml -f compose.proxy.yaml ps`로 `cloudflared`와 `frontend`가 healthy인지 확인하고, 아니면 해당 서비스 로그를 봅니다. 장비를 고칠 수 없으면 운영 담당이 사용자에게 공지합니다. |
| 프록시로 접속하면 로그인이 유지되지 않음 | `BASE_PATH`가 실제 접속 경로와 다름(쿠키 `Path`가 어긋남) | `.env`의 `BASE_PATH`를 접속 경로와 맞추고 `--build`로 다시 빌드합니다. |
| 공휴일이 안 들어옴 | 키 없음 또는 외부 API 실패 | 백엔드 로그의 `공휴일 갱신` 줄을 확인하고, 관리자 화면에서 수동 갱신합니다. |
| 재부팅 후 Colima가 안 뜸 | Docker Desktop의 `docker`를 써서 launchd에서 `docker not found` | 2.1절대로 Homebrew `docker`를 설치하고, 지금은 `colima start`로 띄웁니다(3절). |
| 컨테이너가 하나도 안 보이고, 다시 띄우면 포트 충돌 | `docker` context가 Docker Desktop(`desktop-linux`)으로 바뀜 | `docker context use colima` 뒤 `docker compose -f compose.yaml ps`. 새로 띄우지 않습니다. |
| `Bootstrap failed: 5: Input/output error` | 같은 launchd 작업을 두 번 등록 | 이미 등록된 상태입니다. 다시 등록하려면 `bootout` 먼저(4.3절). |
| 메신저에서 복사한 명령이 오류 | 메신저가 백슬래시(`\`)나 `*`를 지움 | 이 문서 파일에서 직접 복사합니다. |

## 9. 아직 없는 것

명세의 운영·인수 조건 중 아직 구현하지 않은 항목입니다. 구현되면 해당 절을 채웁니다.

| 항목 | 명세 요구 | 상태 |
| --- | --- | --- |
| 사내 도메인 연결 | 사내 도메인 + HTTPS로 접속 | 구성과 임시 주소 확인은 2.5절. 토큰·도메인 연결은 운영 측이 운영 Mac에서 진행 |
| 운영 Mac 실측 | 운영 장비에서 설치·재부팅 확인 | 대체 장비(M5, Colima)에서 설치·백업·복구·재부팅을 확인(2026-11-22, #49). 운영 Mac(M1)은 운영 측 첫 설치 때 2.6절 목록으로 확인 |
| 운영 로그인 | 회사 Google 계정 로그인 | 운영 측이 붙이기로 함. 그전까지 `demo`(2.2절 주의) |
| 물어보기(ASK) | 운영 장비 안에서 질문 분류·문서 검색 | `ASK_NLP_ENABLED=true`에서 질문 검색과 예시 준비를 사용합니다. 관리자 챗봇 관리에서 의도·예시·Q&A·답 없음 기록을 처리하고 합성 평가 CSV를 재생할 수 있습니다. 후보·구절 기본 기준값은 각각 `0.4`입니다. 업무 관련성이 있어도 검증된 근거가 없는 질문에 후보가 표시될 수 있어, 바로 답하기 기본값은 `false`로 유지합니다. |
