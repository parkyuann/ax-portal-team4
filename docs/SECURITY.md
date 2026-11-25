# 보안 점검 결과

포털을 운영 측에 넘기기 전에 확인한 보안 항목과 결과입니다. 점검은 OWASP Top 10(2021) 분류를 기준으로 했고, 운영 구성(접속 프록시 뒤 HTTPS, 장비 포트 비공개)을 전제로 합니다.

- 점검일: 2026-11-19 (HSTS와 2.1절 조치 기준은 2026-11-23 추가, PR·이슈 상태 갱신 2026-11-25)
- 대상: `dev` `6e15322` (로컬에서 `docker compose up -d --build`로 띄운 backend·frontend, 예시 데이터 계정)
- 점검 뒤 병합된 기능(CSV·설정 가져오기 #175·#176, 처리 재전송 방지 #192, 물어보기 검색 연동 #193, 연동 과정 요약 목록 #194, 외부 키 전체 고유 #195, 화면 실제 API 전환 #198, 개인정보 질문 가려서 기록 #199)은 이 점검 범위 밖입니다. 각 PR의 테스트로만 확인했습니다.
- 환경: Windows Docker Desktop(x86_64) 로컬. 운영 장비(Apple Silicon Mac)와 Cloudflare Tunnel 경유 확인은 배포 리허설(#49)에서 다시 봅니다.
- "확인"은 실제 요청이나 명령으로 본 것, "코드 확인"은 코드를 읽어 판단한 것입니다.

## 1. 결과 요약

| 분류 | 항목 | 결과 | 방법 |
| --- | --- | --- | --- |
| 접근 통제 (A01) | 로그인하지 않은 요청 | 401 | 확인 |
| | 담당자가 관리자 API 조회·쓰기 | 403 | 확인 |
| | 담당자가 문서 업로드(관리자 기능) | 403 | 확인 |
| | 리더·담당자의 조회·처리 범위 | 운영 측 최종 답변 기준으로 맞춤(#149, 2026-11-23 병합, #122 닫힘) | 테스트(`ScopeByAreaTest`) |
| | 업로드 파일 경로가 저장 폴더를 벗어나는지 | 저장·읽기 때 기준 폴더 밖이면 거부(`DocumentStorage.resolve`) | 코드 확인 |
| 암호화 (A02) | 전송 구간 | HTTPS는 Cloudflare Tunnel이 끝냄. 장비 포트를 열지 않음(4절) | 구성 확인 |
| | 세션 쿠키 | `HttpOnly`, `SameSite=Lax`. HTTPS 프록시 뒤(`X-Forwarded-Proto: https`)에서는 `Secure`도 붙음 | 확인 |
| | HSTS | HTTPS로 들어온 응답(`X-Forwarded-Proto: https`)에 `Strict-Transport-Security: max-age=31536000 ; includeSubDomains`. `/api/`는 Spring Security 기본값, 화면은 nginx가 같은 값으로 붙임. `http`로 직접 접속한 로컬 개발에는 붙이지 않음(2026-11-23) | 확인 |
| | 장비 밖 백업 | age 공개키로 암호화(배포 가이드 4.3절) | 확인(#131 시험) |
| 주입 (A03) | SQL | JPA·`JdbcTemplate`·`@Query`가 모두 바인딩 변수 사용. 문자열을 이어 붙인 SQL 없음 | 코드 검색 |
| | 화면 출력(XSS) | React 기본 이스케이프. `dangerouslySetInnerHTML`·`innerHTML`·`eval` 사용 없음 | 코드 검색 |
| 설계 (A04) | 동시 완료·재전송 | 조건부 업데이트·버전 필드로 한 건만 성공(`TaskConcurrencyTest`) | 테스트 |
| 설정 (A05) | 운영 구성의 열린 포트 | `compose.yaml`(+`compose.proxy.yaml`)에 `ports` 없음. 로컬 개발용 `compose.override.yaml`만 `127.0.0.1`에 연결 | 확인 |
| | 관리 엔드포인트 | actuator는 `health`만 공개, `/actuator/env`는 401. 프록시 경로에는 노출 안 됨. 연동 확인용 임시 색인 엔드포인트(`/api/admin/nlp`)는 `NLP_MANUAL_TRIGGER=false`(기본)면 등록되지 않고, 켜도 관리자만 호출할 수 있음(`AdminGuard`) | 확인(actuator), 코드 확인(`/api/admin/nlp`) |
| | 오류 응답 | 공통 형식(`code`, `message`, `requestId`)만 내려가고 예외·스택은 숨김 | 확인 |
| | 서버 정보 노출 | API 응답은 Spring Security가 `X-Content-Type-Options`·`X-Frame-Options`를 붙임. 화면 응답의 보안 헤더와 nginx 버전 숨김은 #136에서 추가(2026-11-20 병합, 그 PR에서 확인) | 확인 |
| | 컨테이너 실행 사용자 | backend·frontend·nlp 모두 non-root | Dockerfile 확인 |
| 취약한 구성요소 (A06) | 이미지(OS 패키지·jar·Python) | CI가 `main` PR마다(합치기 직전) Trivy로 HIGH·CRITICAL(수정판 있는 것) 검사, 발견 시 실패. 공용 러너 부하로 작업 브랜치 push에서는 돌리지 않음(운영 측 공지 2026-11-24). 기한부 예외 없음(`.trivyignore`에 남은 줄 없음, #145) | CI |
| | 화면 의존성 | CI `npm audit --omit=dev --audit-level=high` | CI |
| 인증 (A07) | CSRF | 상태를 바꾸는 요청에 토큰이 없거나 틀리면 403 | 확인 |
| | 세션 고정 | 로그인하면 세션 ID가 바뀜 | 확인 |
| | 세션 만료 | 마지막 사용 후 4시간, 최대 12시간(운영 측 답변 기준). 비활성 사용자는 다음 요청부터 차단 | 테스트·설정 |
| | 로그인 실패 응답 | 없는 이메일과 이름이 틀린 경우 같은 응답(`EMPLOYEE_NOT_FOUND`)이라 등록 여부를 알 수 없음 | 확인 |
| | 시험용 로그인(`demo`) | **남은 위험** (2절) | 설정 확인 |
| 무결성 (A08) | 업로드 파일 형식 | 내용이 `%PDF-`로 시작하지 않거나 형식이 PDF가 아니면 415 | 확인 |
| | 업로드 크기 | 20MB 초과는 413 `FILE_TOO_LARGE`(JSON). nginx 한도 26m는 backend 판정이 먼저 나오도록 여유를 둔 값 | 확인 |
| | CI 도구 고정 | Trivy 설치본을 버전·SHA256으로 고정, Actions는 커밋 해시로 고정 | CI 설정 |
| 기록·감시 (A09) | 감사 기록 | 할 일 완료·취소·확인은 처리 기록(`completion_logs`)에, 과정·사용자 승인·문서·템플릿·휴일 변경은 감사 로그에 지우지 않고 쌓음 | 코드 확인 |
| | 운영 관찰 | 컨테이너 로그 14일 보관, 디스크 경고(#128). 백업 실패 알림(#137, 2026-11-20 병합) | 시험 |
| | 로그의 개인정보 | 이름·이메일을 직접 남기지 않음. 처리하지 못한 예외 메시지에 입력값이 섞일 수 있어 로그를 개인정보로 다룸(배포 가이드 4.5절) | 코드 확인 |
| SSRF (A10) | 서버가 외부로 보내는 요청 | 특일정보 API·메신저 웹훅·`nlp` 내부 주소만. 모두 설정값이고, 외부 링크 문서의 주소는 저장만 하고 서버가 가져오지 않음 | 코드 확인 |
| 비밀값 | 저장소 | 작업 트리 Trivy 비밀값 검사 0건, 전체 git 이력에서 웹훅·개인키·클라우드 키 패턴 0건, `.env`가 커밋된 적 없음 | 확인 |

## 2. 남은 위험

| 위험 | 영향 | 대응 |
| --- | --- | --- |
| 시험용 로그인(`AUTH_MODE=demo`)은 계정 소유를 증명하지 않음 | 등록된 이메일과 이름을 아는 사람은 그 사람으로 로그인 가능. 시도 횟수 제한도 없음 | 해커톤 기간에는 접속 주소를 공개하지 않음(운영 측 결정). 실제 운영 전에 운영 측이 Google 로그인을 붙이고 `demo`를 끔(배포 가이드 2.2절) |
| 연동 API(서비스 토큰) 만료 | 토큰에 만료 기한이 없음. 유출되면 관리자가 폐기할 때까지 허용 사업의 요약을 읽을 수 있음(읽기 전용, 이름·메모 없음) | 명세 17절이 만료 정책을 환경별 확인으로 둠. 유출이 의심되면 OPS08로 폐기(즉시 401), 호출 기록(`api_call_logs`)으로 사용 여부 확인. 사람 세션으로 연동 API 호출 불가·서비스 토큰으로 일반 API 호출 불가(401 `WRONG_AUTH_TYPE`)·해시만 저장은 테스트로 확인(`ServiceTokenTest`). 연동 API는 다른 시스템의 서버가 부르는 용도라 CORS를 열지 않음(저장소에 CORS 설정 없음). 브라우저에서 다른 출처로 직접 부르는 요구가 생기면 허용 출처를 설정값으로 따로 정함 |
| 자동 로그인과 FileVault | 자동 로그인을 쓰려면 FileVault를 꺼야 해서 장비 분실 시 `data/`·장비 안 `backups/`를 읽을 수 있음 | 운영 측 결정. 화면 잠금과 잠긴 공간 보관 권장(배포 가이드 3절) |
| CSP 미설정 | 스크립트 주입이 생겼을 때 피해를 줄이는 추가 방어가 없음 | 화면 라이브러리의 인라인 스타일 때문에 CSP는 범위 밖. HSTS는 애플리케이션이 붙임(1절) |

## 2.1 의존성·이미지 취약점 조치 기준

CI가 아래 기준으로 검사하고, 기준을 넘으면 실패해 병합할 수 없습니다. 화면 의존성은 push마다, 실행 이미지는 `main`으로 올리는 PR마다 검사합니다(운영 측 공지 2026-11-24, 공용 러너 부하 때문에 무거운 이미지 검사는 합치기 직전 한 번만). 운영 측은 이 표만 보고 "지금 고쳐야 하는지, 예외로 둬도 되는지"를 판단합니다.

| 검사 대상 | 도구 | CI를 실패시키는 것 |
| --- | --- | --- |
| 실행 이미지 3개(backend·frontend·nlp: OS 패키지, Java jar, Python 패키지) | Trivy (`ci.yml` image 잡) | 심각도 CRITICAL·HIGH 중 **수정판이 나온 것** |
| 화면 의존성(실행 번들에 들어가는 것) | `npm audit --omit=dev --audit-level=high` | 심각도 high·critical. 개발 도구(devDependencies)는 실행 이미지에 들어가지 않아 제외 |

| 경우 | 조치 | 기한 |
| --- | --- | --- |
| CRITICAL·HIGH, 수정판 있음 | **반드시 고친다.** 의존성 버전을 올리거나 이미지를 다시 빌드한다(배포 가이드 5절) | 병합 전(CI가 막음) |
| CRITICAL·HIGH, 수정판 있음, 하지만 바로 올릴 수 없음(베이스 이미지가 버전을 고정한 경우 등) | 아래 예외 조건을 **모두** 만족할 때만 `.trivyignore`에 만료일을 붙여 잠시 제외한다 | 만료일까지(최대 1개월). 만료되면 CI가 다시 실패한다 |
| CRITICAL·HIGH, 수정판 없음 | CI는 통과한다(`ignore-unfixed`). 고칠 방법이 없으므로 수정판이 나오면 위 첫 줄로 처리한다 | 수정판이 나온 뒤 첫 재빌드 |
| MEDIUM·LOW | CI는 막지 않는다. 정기 재빌드(배포 가이드 5절, 예: 월 1회)로 수정판을 따라간다 | 정기 재빌드 때 |

예외(`.trivyignore`) 조건:

1. 쓰지 않는 기능의 취약점이거나, 공격하려면 Docker 내부 네트워크 안에 있어야 하는 것(장비 포트를 열지 않는 구성이 전제)
2. 줄마다 만료일(`exp:YYYY-MM-DD`), 이유, 영향 범위, 지울 조건을 적는다
3. 후속 이슈를 연다. 지금은 남은 예외가 없다(프론트 nginx 1.30.6 6건은 1.30.7로 올려 예외를 지움, #145·#174)
4. 만료를 연장할 때는 근거를 다시 확인하고 새 만료일과 이유를 적는다. 이유 없이 날짜만 늦추지 않는다

## 3. 운영 측 인수 때 할 일

2절의 남은 위험 중 운영 측이 정하거나 설정해야 하는 것을 모았습니다.

- [ ] 시험용 로그인(`AUTH_MODE=demo`)을 끄고 Google 로그인을 붙입니다(배포 가이드 2.2절).
- [ ] 사내 도메인으로 접속해 응답 헤더에 `Strict-Transport-Security`가 있는지 확인합니다(브라우저 개발자 도구 > 네트워크, 또는 `curl -sI https://<사내 주소><BASE_PATH>/ | grep -i strict`). 포털이 붙이는 값은 1년(`max-age=31536000`)·하위 도메인 포함입니다. 운영 측 답변(2026-11-23)에 따라 팀은 애플리케이션 수준까지만 설정했고, Cloudflare의 HSTS 설정(preload 등)을 더할지는 운영 측이 정합니다. 한 번 받은 브라우저는 1년 동안 이 주소를 `http`로 열지 않으므로, 사내 도메인을 HTTPS로 계속 쓸 수 있는지 먼저 확인합니다. `includeSubDomains`는 포털이 붙는 호스트의 하위 도메인 전체에 적용됩니다. 포털 주소가 전용 하위 도메인(예: `portal.<회사 도메인>`)이면 그대로 두고, 회사 공용 도메인 아래 경로(`BASE_PATH`)로 붙는다면 그 도메인의 다른 사내 서비스까지 1년 동안 HTTPS로만 열리게 되므로 `includeSubDomains`를 뺄지 먼저 정합니다. 빼려면 화면은 `frontend/nginx.conf.template`의 값을, `/api/`는 지금 Spring Security 기본값(하위 도메인 포함)을 쓰므로 `SecurityConfig`에 HSTS 설정을 따로 넣어야 합니다.
- [ ] 자동 로그인과 FileVault 중 무엇을 쓸지 정합니다. 자동 로그인을 쓰면 화면 잠금과 장비 보관 위치를 함께 정합니다(배포 가이드 3절).
- [ ] 비밀값은 리허설·시연에 쓴 값을 이어 쓰지 않고 운영용으로 새로 만듭니다. 대상: `POSTGRES_PASSWORD`, `HOLIDAY_API_KEY`(특일정보 API 키는 인수 후 운영 측 계정으로 새로 발급), `ALERT_WEBHOOK_URL`(운영 Slack 채널), `BACKUP_AGE_RECIPIENT`(백업 암호화 키), `CLOUDFLARE_TUNNEL_TOKEN`.
- [ ] `.trivyignore`에 남은 예외가 있으면 만료일과 이유를 2.1절 조건으로 확인합니다(인계 시점에는 남은 예외 없음, #145). 인수 후에는 만료 전 확인 담당이 운영 측입니다. 만료되면 CI가 다시 실패하므로, 그 전에 2.1절 기준으로 고칠지 연장할지 정합니다.

## 4. 다시 확인하는 방법

로컬에서 `docker compose up -d`로 띄우고 예시 데이터를 넣은 뒤(배포 가이드 6절) 확인합니다. 화면 주소는 `http://127.0.0.1:3000`입니다.

```bash
B=http://127.0.0.1:3000/api
curl -s -o /dev/null -w '%{http_code}\n' $B/me                                # 401
curl -s -c cj -b cj $B/auth/config                                             # csrfToken 확인
curl -s -o /dev/null -w '%{http_code}\n' -b cj -X POST $B/auth/logout          # CSRF 없음: 403
docker compose -f compose.yaml -f compose.proxy.yaml config | grep -E 'published|host_ip'   # 출력 없음 = 열린 포트 없음
```

- 한글 이름이 든 로그인 본문은 Windows Git Bash에서 명령줄 인자로 넘기면 인코딩이 바뀌어 422가 납니다. 본문은 파일이나 표준입력(`--data-binary @-`)으로 넘깁니다.
- 비밀값 검사: `docker run --rm -v "$PWD":/src:ro aquasec/trivy:0.76.1 fs --scanners secret --skip-dirs /src/frontend/node_modules --skip-dirs /src/data --skip-dirs /src/backups --skip-files /src/.env /src`
