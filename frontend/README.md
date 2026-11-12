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

## 관리자 과정 관리 목업 검수

`npm run dev`로 실행한 개발 서버에서 다음 주소를 엽니다. BASE_PATH 설정이 있다면 해당 접두사를 붙입니다.

| 시나리오 | 경로 |
| --- | --- |
| 목록 복원 | `/workspace?view=courses&q=COURSE&page=2` → 상세 → 목록으로 |
| 조직·상태 필터 복원 | `/workspace?view=courses&q=COURSE&orgUnitId=org-1&status=ONGOING` → 상세 → 목록으로 |
| 정상 상세 | `/workspace?view=courses&courseId=course-1` |
| 수정 진입 | `/workspace?view=courses&courseId=course-1&mode=edit` |
| 접근 거부 | `/workspace?view=courses&courseId=course-forbidden` |
| 과정 없음 | `/workspace?view=courses&courseId=course-missing` |

FE03.01의 상세·수정 진입 및 접근 오류는 목업으로 처리합니다. 상세 조회는 동기 목업이므로 별도 로딩 상태가 없고, 조회 대상이 없으면 404 화면을 표시합니다. 403·404는 재시도 대신 목록 복귀를 제공합니다. 수정 입력·저장은 FE03.02, 실제 권한·조회 및 서버 오류 검증은 FE03.90 범위입니다.
