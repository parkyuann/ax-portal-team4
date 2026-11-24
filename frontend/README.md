# 프론트엔드

React, TypeScript, Tailwind CSS, Ant Design을 사용합니다. 개발 서버와 빌드는 Vite를 사용합니다.

## 실행

Node.js 24.x와 npm을 사용합니다. 저장소 루트에서 다음을 실행합니다.

```sh
cd frontend
npm ci
npm run dev
```

터미널에 표시된 주소(기본 `http://localhost:5173`)를 브라우저에서 엽니다. 개발 서버는 기본적으로 로컬 접속만 허용합니다.

```sh
npm run build
npm run preview
```

빌드 전에 TypeScript 타입 검사를 실행합니다. 타입 검사만 실행하려면 `npm run typecheck`를 사용합니다. 빌드 결과는 `dist/`에 생성합니다. `preview`는 빌드 결과의 로컬 확인용입니다.

## 구성과 스타일 규칙

- `src/main.tsx`: React 진입점과 공통 디자인 시스템 연결
- `src/App.tsx`: 인증 화면과 개발 미리보기 진입 경로 선택
- `src/features/auth`: 로그인, 가입 상태, 인증 API 계약
- `src/features/assignee`: 담당자 홈과 할 일 목록
- `src/features/leader`: 리더 홈, 진행률, 승인 및 처리 기록
- `src/features/tasks`: 공통 업무 상세, 취소, 이력과 업무 타입
- `src/shared`: 공통 레이아웃과 디자인 시스템
- `src/dev`: 개발용 미리보기와 목업 처리
- `src/styles.css`: Tailwind theme/utilities와 최소 전역 스타일
- `vite.config.js`: React와 Tailwind Vite 플러그인
- UI 컴포넌트는 Ant Design, 배치·간격·반응형 스타일은 Tailwind를 우선 사용합니다.
- Ant Design과 기본 스타일이 충돌하지 않도록 Tailwind Preflight는 가져오지 않습니다.
- 라우팅·상태관리·HTTP 클라이언트 등 추가 라이브러리는 아직 설치하지 않았습니다.
- `.npmrc`의 `save-exact=true`와 `package-lock.json`으로 버전을 관리합니다. 팀원은 `npm ci`로 설치합니다.
- 브라우저에 포함되는 코드나 `VITE_` 환경변수에는 비밀값을 넣지 않습니다.

## 직접 의존성과 라이선스

| 패키지 | 용도 | 라이선스 |
|---|---|---|
| react / react-dom | UI와 DOM 렌더링 | MIT |
| antd | 공통 UI 컴포넌트 | MIT |
| tailwindcss / @tailwindcss/vite | 유틸리티 CSS 및 빌드 연동 | MIT |
| vite / @vitejs/plugin-react | 개발 서버·빌드 및 React 연동 | MIT |

버전은 `package.json`, 전이 의존성은 `package-lock.json`에서 확인합니다.

## 검증 범위와 남은 작업

- 요구사항 ID: 해당 없음. 사용자 요청에 따른 프론트엔드 개발 환경 구성이며 업무 기능 구현은 아닙니다.
- 2026-10-29 공식 명세 페이지 접근 실패. 로컬 명세 조회본도 없어 명세 최신성과 세부 인수 조건은 미확인입니다.
- Node.js 24.14.0 / npm 11.9.0 / Windows에서 `npm run build` 성공.
- `npm run dev -- --host 127.0.0.1`로 개발 서버 시작 로그를 확인했습니다. HTTP 요청 검증은 실행 환경의 소켓 접근 제한으로 실패했으며 응답 정상 여부는 미확인입니다.
- 설치 시 npm audit 결과 취약점 0건. 향후 동일 결과를 보장하지 않습니다.
- 초기 빌드에서 500 kB 초과 청크 경고가 발생합니다. 실제 화면 구성 시 코드 분할·번들 분석이 필요합니다.
- 브라우저의 화면·클릭·콘솔, Mac/Linux 실행과 Docker Compose 연동은 별도 검증이 필요합니다.
- 자동 테스트·린트·CI는 아직 구성하지 않았습니다.

## 설정 참고

- [Tailwind CSS Vite 설정](https://tailwindcss.com/docs/installation/using-vite)
- [Ant Design Vite 설정](https://ant.design/docs/react/use-with-vite/)

## 세션 인증과 업무 진입 (#75)

- `/login`, `/approval`, `/workspace`는 서버 세션과 `/api/me` 결과로 분기합니다. BASE_PATH 접두사를 공통 적용합니다.
- 개발 중에도 같은 로그인 및 업무 경로로 진입합니다. 지원하는 모의 API는 아래 MSW 설정으로 확인합니다.
- 업무 화면의 데이터·저장은 아직 목업이며, 로그인·가입 상태·재신청·사업/역할 전환만 인증 API를 호출합니다.
- 로컬 개발 서버의 API 프록시는 `http://127.0.0.1:8080`을 사용합니다. 백엔드와 BASE_PATH를 일치시킵니다.
- 실제 변경·검증·트러블슈팅은 [인증 구현 기록](../docs/daily/2026-11-15/frontend.md)과 [후속 트러블슈팅](../docs/daily/2026-11-16/frontend.md)을 참고합니다.


## 로컬 Docker UT (11/17~18)

PR #103 리뷰 수정 코드 기준. 실제 로그인 진입은 `http://localhost:3000/login`, 업무 화면은 `/workspace`입니다. DB·백엔드는 기존 Compose 서비스를 사용하고 frontend 이미지를 현재 PR 소스로 빌드합니다.

| 역할 | 이메일 | 이름 | 확인할 흐름 |
| --- | --- | --- | --- |
| 관리자 | admin01@example.com | 여도담 | 사업 전환·과정 목록·상세·등록 진입 |
| 담당자 | user01@example.com | 강가온 | 담당자 홈·할 일 목록·로그아웃 |
| 조직1/영역2 리더 | lead01@example.com | 엄하늘 | 조직·영역 리더 역할 전환 |
| 조직2 리더 | lead02@example.com | 안새봄 | 조직2 리더 홈·로그아웃 |

- 계정 기준은 `seed/dev-seed.sql`. 기존 DB에 시드를 반복 적용하지 않습니다. 이번 준비에서는 DB 데이터를 변경하지 않았습니다.
- `AUTH_MODE=demo`, BASE_PATH를 프론트·백엔드에 동일 적용합니다. 현재 로컬 UT는 빈 BASE_PATH입니다.
- DB·백엔드가 준비된 로컬 Compose에서 현재 브랜치 기준 `docker compose up -d --build frontend`로 프론트를 빌드합니다. 빌드 중 다른 작업 브랜치 소스를 섞지 않습니다.
- 업무 데이터는 중립 예시 데이터이며 목업 저장은 브라우저 상태에 반영됩니다. 실제 업무 데이터 API 연동 검증으로 해석하지 않습니다.
- GLOBAL VIEWER는 백엔드 수정 반영 확인 전까지 UT 계정에서 제외합니다.
- 서버 유휴4시간·최대12시간 정책을 방해하지 않도록 자동 폴링 없이 최초 진입·focus·popstate에서 세션을 확인합니다. 실제 수시간 경과 검증은 별도입니다.

## 원격 개발 API 연결

저장소 루트의 로컬 `.env`에 `DEV_API_TARGET`(백엔드 origin), `DEV_API_BASIC_USERNAME`, `DEV_API_BASIC_PASSWORD`를 설정하고 Vite를 재시작합니다. Basic 인증 값은 Vite 서버에서만 사용하며 `VITE_` 변수에 넣지 않습니다. 브라우저는 계속 로컬 `/api`를 호출합니다. 이 설정은 `npm run dev` 전용이며 Docker/nginx에는 적용되지 않습니다. 로컬 HTTP 개발을 위해 프록시 응답의 쿠키 Domain과 Secure 속성을 조정합니다. 원격 API의 BASE_PATH는 로컬 BASE_PATH와 같아야 합니다.

### 관리자 MSW

개발 중 관리자 API 계약을 검증할 때 MSW를 켭니다. MSW 3.0.7은 MIT 라이선스 개발 의존성입니다. 감사 로그(OPS05), 서비스 토큰 목록(OPS06), 과정 CSV 가져오기(IMP01~04), 설정 JSON 내보내기(IMP05), 할 일 템플릿(TPL01~04)에 모의 응답을 반환합니다. 인증과 기준정보는 Vite 프록시를 통해 설정된 서버로 전달합니다.

PowerShell에서 `frontend/`를 기준으로 실행합니다.

```powershell
npm ci
$env:VITE_MOCK_ADMIN_AUDIT = 'true'
npm run dev -- --host 127.0.0.1 --port 5202
```

[일반 로그인 화면](http://127.0.0.1:5202/login)에서 개발용 관리자 계정으로 로그인한 뒤 **리포트 → 감사 로그**로 이동합니다. 관리자 홈의 최근 감사 이력과 감사 로그 목록은 동일한 OPS05 모의 데이터를 사용합니다. **설정 → API 서비스 토큰 목록**은 OPS06 모의 데이터를 표시합니다. **설정 → 백업·복원**에서는 IMP05 모의 JSON 파일을 내려받을 수 있습니다. 할 일 템플릿 화면에는 Figma 기준 예시 10건이 표시되며 추가·수정은 현재 탭에서만 유지됩니다. 영역은 실제 기준정보 API를 사용합니다. 개발자 도구의 Network에서 요청을 확인할 수 있습니다. OPS05 명세는 조직·영역·과정·실행자 검색을 입력으로 제공하지 않아 MSW 모드에서는 해당 필터를 표시하지 않습니다.

과정 CSV는 **과정·담당자 배정 목록 → CSV로 가져오기**에서 양식을 받거나 파일을 선택한 뒤 **Dry Run 실행**을 누릅니다. 행별 결과를 검토하고 **검증 취소** 또는 **최종 적용 승인 → 적용 확인**을 선택합니다. 오류가 있으면 **오류 행을 제외하고 정상 행만 적용합니다**를 먼저 체크해야 합니다. 적용한 과정은 같은 탭의 사업별 과정 목록과 상세에서 조회되며 새로고침하면 초기화됩니다. CSV 서버 저장과 업무 생성은 백엔드 구현 이후 검증합니다.

끄려면 개발 서버를 종료하고 `Remove-Item Env:VITE_MOCK_ADMIN_AUDIT` 실행 후 재시작합니다. 일반 개발 모드와 운영 빌드에서는 MSW를 시작하지 않습니다. 백엔드의 OPS05가 준비되면 기존 요청 함수와 DTO를 재사용해 실제 감사 조회 경로로 전환할 수 있습니다.

## 담당자 업무 API 개발 검증

로컬 개발 DB에는 마이그레이션 적용 후 저장소의 `seed/dev-seed.sql`을 사용합니다. 기존 시드 계정이 있으면 해당 계정으로 로그인합니다. 예를 들어 사업 1의 담당자는 `user01@example.com` / `강가온`입니다. 이 시드는 인증·사업·조직·영역 데이터이며 과정과 업무는 포함하지 않습니다.

실제 빈 목록 외에 완료·취소·오류를 재현하려면 PowerShell에서 아래의 `<businessId>`를 로그인 후 `/api/me` 응답의 `activeBusinessId`로 바꿉니다.

```powershell
$env:VITE_MOCK_ASSIGNEE_BUSINESS_ID = '<businessId>'
npm run dev
```

지정한 사업에는 검증용 과정 3개, 내 할 일 13개(오늘 마감 3개), 일정 2개, 알림 3개와 PDF 문서 3개가 표시됩니다. 업무와 문서 API는 MSW가 처리하며 로그인·사업·영역·기존 과정 조회는 개발 서버를 사용합니다. 검증 업무의 제목은 `검증용 업무`로 표시됩니다. `reviewed`는 확인 이력이 있는 취소 대상, `conflict`는 최초 제출 시 409, `forbidden`은 403, `server-error`는 500을 반환합니다. 모의 변경은 브라우저 탭 메모리에 있으며 새로고침하면 초기화됩니다. 실제 응답을 확인하려면 변수 제거 후 개발 서버를 재시작합니다.
