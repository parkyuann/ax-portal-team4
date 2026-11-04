# IT Lab AX 포털 API 사용 가이드

[API 명세](API_SPEC.md) v0.3.0 기준 · 2026-10-30

API 조회·상태 변경·파일 업로드·오류 처리를 위한 JavaScript 호출 예제입니다. 전체 필드·권한·응답 형식은 [API 명세](API_SPEC.md)를 확인합니다.

## 1. 호출 방식

웹 클라이언트에서 HTTP fetch로 조회·생성·수정·삭제를 호출합니다.

- API 경로: BASE_PATH + /api. 예: BASE_PATH=/portal이면 /portal/api/me.
- 같은 출처 프록시를 기본으로 하며 배포 환경에 맞게 API 주소를 설정합니다.
- 성공 응답은 DTO 직접 반환입니다. result.data가 아닌 result 자체를 사용합니다.
- 목록은 items/page/size/totalElements/totalPages입니다.
- 204 응답에는 본문이 없습니다.
- 세션은 쿠키로 전달하며 상태 변경은 X-CSRF-Token을 보냅니다.
- 서비스 Bearer 토큰은 외부 연동 서버용입니다. 브라우저 코드·localStorage에 넣지 않습니다.
- 실제 DB bigint ID는 문자열로 다룹니다. 아래 B-1/T-1 등은 설명용 가상 ID이며 실제 응답의 ID로 교체합니다. 할 일 이름은 task.title을 표시하고 templateName은 원본 템플릿 참조 정보로 사용합니다.

## 2. 공통 요청 함수

아래 JavaScript 예제를 같은 모듈에 두고 이후 예제에서 재사용합니다. apiBase는 앱이 배포되는 BASE_PATH에 맞게 한 곳에서 설정합니다.

```js
const apiBase = '/api'; // BASE_PATH=/portal이면 '/portal/api'
let csrfToken = null;

class ApiError extends Error {
  constructor(status, detail) {
    super(detail.message ?? '요청에 실패했습니다.');
    this.status = status;
    this.code = detail.code ?? 'UNKNOWN_ERROR';
    this.fields = detail.fields ?? [];
    this.requestId = detail.requestId ?? null;
    this.retryable = detail.retryable ?? false;
  }
}

async function api(path, options = {}) {
  const { method = 'GET', body, headers: extraHeaders, signal } = options;
  const headers = new Headers(extraHeaders);
  const isMutation = !['GET', 'HEAD'].includes(method.toUpperCase());

  if (isMutation) {
    if (!csrfToken) throw new Error('먼저 인증 설정을 조회하세요.');
    headers.set('X-CSRF-Token', csrfToken);
  }

  let payload;
  if (body instanceof FormData) {
    payload = body; // Content-Type은 브라우저가 boundary와 함께 설정
  } else if (body !== undefined) {
    headers.set('Content-Type', 'application/json');
    payload = JSON.stringify(body);
  }

  const response = await fetch(apiBase + path, {
    method,
    credentials: 'same-origin',
    cache: 'no-store',
    headers,
    body: payload,
    signal,
  });

  if (response.status === 204) return undefined;

  const text = await response.text();
  let result;
  try {
    result = text ? JSON.parse(text) : null;
  } catch {
    throw new ApiError(response.status, {
      code: 'INVALID_RESPONSE',
      message: '서버 응답 형식을 확인해 주세요.',
    });
  }

  if (!response.ok) {
    throw new ApiError(response.status, result?.error ?? {});
  }
  return result;
}

async function refreshAuthConfig() {
  const config = await api('/auth/config');
  csrfToken = config.csrfToken;
  return config;
}
```

이 함수는 JSON API 전용입니다. PDF·export 파일에는 아래 별도 방식을 사용합니다. 네트워크 실패나 잘못된 응답을 자동으로 재전송하지 않습니다. 세션 만료·CSRF 갱신 등 환경별 적용 조건은 API 명세 17절을 확인합니다.

## 3. 로그인·사용자 컨텍스트

```js
const config = await refreshAuthConfig();

if (config.mode === 'DEMO') {
  const context = await api('/auth/login', {
    method: 'POST',
    body: {
      email: 'user1@example.com',
      name: enteredName, // 로그인 폼 입력값
    },
  });
  // context.user.status === 'PENDING'이면 승인 대기 화면 표시
  await refreshAuthConfig(); // 로그인 후 세션에 맞는 CSRF 값 재조회
}
```

현재 데모는 이메일·이름 로그인입니다. 비밀번호를 입력·전송·저장하지 않습니다. 본래 운영 방식은 Google 로그인이며 DEMO API는 서버가 데모 모드에서만 허용해야 합니다. 로그인 화면은 백엔드 없이 표시되고 제출 시 API를 호출합니다. 직접 /approval 진입 시에는 서버 세션을 검사합니다.

별도 회원가입 API/화면은 없습니다. POST /auth/login에 {email,name}만 보내면 서버가 DB 정보를 조회합니다. 최초 사용자는 자동으로 PENDING 신청을 생성하고 기존 사용자는 기존 상태를 보존합니다. GET /me/application의 조직·요청 역할·신청 시각을 자동 표시합니다. ACTIVE+역할 보유는 승인 완료 상태, PENDING/REJECTED는 /approval로 이동합니다. DB 일치 정보가 없으면 가입 폼으로 보내지 않고 오류를 안내합니다. 서버 미구현 계약입니다.

```js
const context = await api('/me');

await api('/me/context', {
  method: 'PATCH',
  body: {
    businessId: 'B-1',
    roleAssignmentId: 'RA-1',
  },
});
// 사업·역할 전환 뒤 이전 사업의 목록/상세 캐시를 비우고 재조회
await refreshAuthConfig();

await api('/auth/logout', { method: 'POST', body: {} });
csrfToken = null; // 204: JSON 파싱하지 않음
```

PENDING은 /me·인증 설정·로그아웃·본인 가입 신청 조회를 사용합니다. REJECTED는 본인 신청·재신청 가능 조직 조회와 재신청만 추가 허용합니다. permissions는 UI 표시용이고 서버 권한 검사를 대신하지 않습니다.

### W02 가입 거절·재신청 (API 계약 0.4.0)

서버 미구현 계약입니다. W02는 /me의 PENDING과 REJECTED를 구분해 한 상태만 렌더링합니다. INACTIVE는 이용 중지이며 재신청 화면으로 취급하지 않습니다.

```js
const application = await api('/me/application');
const organizations = await api('/me/application/org-units'); // REJECTED만
await refreshAuthConfig();
await api('/me/application/reapply', {
  method: 'POST',
  body: { orgUnitId: selectedOrgUnitId, version: application.version },
});
const context = await api('/me'); // 성공한 경우에만 상태 재조회
```

409는 최신 상태 재조회 후 확인, 401은 로그인으로 복귀, 422는 입력값 확인으로 처리합니다. 임의 사용자 ID나 역할을 전송하지 않습니다. 승인자의 거절 API는 POST /users/{userId}/reject이며 본인 재신청 API와 권한이 다릅니다. 상세 필드·이력 보존·서버 검증 규칙은 API_SPEC.md의 AUTH08~AUTH10·USR05를 따릅니다.

## 4. 과정·할 일 조회

```js
const params = new URLSearchParams({
  businessId: 'B-1',
  status: 'TODO',
  page: '1',
  size: '20',
  sort: 'dueDate:asc',
});
const page = await api('/tasks/my?' + params);
const tasks = page.items; // page.data.items가 아님

const detail = await api('/tasks/' + encodeURIComponent('T-1'));
const { task, logs } = detail;
```

검색 조건 변경 시 page를 1로 되돌립니다. dueDate=null은 상시 업무이므로 날짜 변환하지 않습니다. 날짜 문자열 YYYY-MM-DD를 UTC Date로 변환해 표시 날짜가 바뀌지 않게 합니다.

## 5. 완료·취소·리더 확인

완료·취소·확인에는 조회한 최신 version과 Idempotency-Key가 필요합니다. 아래 command는 클릭 시 한 번 만들고 네트워크 결과가 불명확한 재시도에도 같은 객체를 유지합니다.

```js
const command = {
  key: crypto.randomUUID(),
  body: { memo: '예시 처리 완료', version: task.version },
};

async function submitCompletion() {
  return api('/tasks/' + encodeURIComponent(task.id) + '/complete', {
    method: 'POST',
    headers: { 'Idempotency-Key': command.key },
    body: command.body,
  });
}

const completedTask = await submitCompletion();
// 네트워크 실패 후 같은 전송을 재시도할 때 submitCompletion() 재호출.
// 사용자가 입력을 변경하거나 새 액션을 시작하면 새 command를 생성.
```

취소는 /tasks/{id}/cancel, 리더 확인은 /tasks/{id}/review로 호출합니다. 두 요청 body는 {version}이고 각 액션에 새 키를 만듭니다. 취소하면 확인 상태도 해제됩니다. 서버가 계산한 새 Task를 반영하고 집계·이력을 재조회합니다.

409 VERSION_CONFLICT는 최신 상세를 조회해 사용자가 변경을 확인하도록 합니다. 최신 version으로 자동 덮어쓰지 않습니다. 단건 액션의 재시도 보장 적용 여부는 API 명세 17절을 확인합니다. 일괄 확인은 다음과 같이 호출합니다.

```js
const reviewCommand = {
  key: crypto.randomUUID(),
  body: { items: [{ taskId: task.id, version: task.version }] },
};
const reviewResult = await api('/tasks/reviews/bulk', {
  method: 'POST',
  headers: { 'Idempotency-Key': reviewCommand.key },
  body: reviewCommand.body,
});
// reviewResult.results의 success/error를 항목별 표시
```

같은 전송의 재시도에는 reviewCommand를 유지합니다. 부분 실패 후 실패 항목만 다시 확인하려면 최신 version을 조회하고 새 키로 새 요청을 만듭니다.

## 6. 과정 등록·일정 수정

```js
const created = await api('/admin/courses', {
  method: 'POST',
  body: {
    businessId: 'B-1',
    externalKey: 'C-EXAMPLE',
    name: '예시 과정',
    startDate: '2026-11-30',
    endDate: '2027-05-28',
    capacity: 30,
    lengthType: 'LONG',
    orgUnitId: 'O-1',
    assignees: [{ areaId: 'A-1', userIds: ['U-1', 'U-2'] }],
  },
});
// created.course, created.generatedTaskCount

const changed = await api(
  '/admin/courses/' + encodeURIComponent(created.course.id),
  {
    method: 'PATCH',
    body: { endDate: '2027-06-04', version: created.course.version },
  },
);
// changed.course, changed.recalculatedCount, changed.preservedCompletedCount
```

assignees를 PATCH에 보내면 배정 전체를 교체합니다. 생략하면 유지합니다. externalKey는 사업 내에서 유일하며 생성 후 PATCH로 변경하지 않습니다. 마감은 서버가 계산합니다.

## 7. CSV 미리보기 → 적용

```js
const form = new FormData();
form.append('file', selectedFile); // 파일 선택 입력의 File

const job = await api('/admin/courses/import?dryRun=true', {
  method: 'POST',
  body: form,
});
const preview = await api(
  '/admin/imports/' + encodeURIComponent(job.id) + '?page=1&size=20',
);
// preview.job, preview.rows.items
```

오류·경고·missingCoursesCount를 화면에 먼저 표시합니다. MISSING 행의 rowNumber는 null입니다. 사용자 확인 후 적용합니다.

```js
const applyCommand = {
  key: crypto.randomUUID(),
  body: {
    skipErrorRows: true, // 오류 행 제외를 사용자가 선택한 경우
    previewRevision: preview.job.previewRevision,
  },
};
const applied = await api(
  '/admin/imports/' + encodeURIComponent(job.id) + '/apply',
  {
    method: 'POST',
    headers: { 'Idempotency-Key': applyCommand.key },
    body: applyCommand.body,
  },
);
// applied.status === 'APPLIED'
```

PREVIEW_STALE이면 파일을 다시 미리보기하고 새 revision으로 검토합니다. 파일에 없는 과정은 삭제하지 않습니다. 취소 API는 PREVIEW만 취소하며 적용된 데이터를 되돌리지 않습니다.

## 8. 물어보기·후보 선택

```js
const result = await api('/ask', {
  method: 'POST',
  body: { businessId: 'B-1', question: '예시 업무 문서는 어디에 있나요?' },
});

if (result.resultType === 'CANDIDATES') {
  // 화면에서 사용자가 후보를 선택한 뒤 호출
  const selected = result.candidates[0];
  if (selected) {
    const answer = await api(
      '/ask/' + encodeURIComponent(result.logId) + '/selection',
      { method: 'POST', body: { intentId: selected.intentId } },
    );
    // answer.resultType에 따라 답변·근거·화면 이동 UI 표시
  }
}
```

위 첫 후보는 호출 문법 예시입니다. 실제 UI는 자동 선택하지 않고 사용자의 선택을 기다립니다. ANSWER는 answer.text, DOCUMENTS는 citations, SCREEN은 허용된 screenPath를 사용합니다. NO_ANSWER는 안내를 표시합니다. 답이 없다고 표시할 때 /ask/{logId}/no-answer를 호출하며 새 질문 로그를 만들지 않습니다.

422 PERSONAL_DATA_DETECTED이면 질문 내용을 수정하도록 안내하고 원문을 클라이언트 로그·분석 도구에 기록하지 않습니다.

## 9. PDF·파일 다운로드·외부 연동

- PDF: apiBase + '/documents/' + encodeURIComponent(documentId) + '/file'을 같은 출처의 뷰어/새 창에서 엽니다. 서버는 매번 권한을 검사합니다.
- export: /admin/export?kind=templates&businessId=B-1을 파일 다운로드로 처리합니다. 공통 JSON 요청 함수로 읽지 않습니다.
- 문서 업로드: FormData로 title/typeId/businessId/effectiveDate/sourceType와 file 또는 url을 전송합니다. Content-Type을 직접 지정하지 않습니다.
- 외부 연동: /integration/...은 서비스 Bearer 전용으로 서버에서 호출합니다. 외부 키는 encodeURIComponent로 인코딩하며 businessId가 필수입니다. 브라우저용 api 함수는 사용하지 않습니다.

## 10. 오류 처리

```js
try {
  await submitCompletion();
} catch (error) {
  if (!(error instanceof ApiError)) {
    // 네트워크 실패 등: 결과가 불명확하면 기존 command를 보존
    throw error;
  }
  if (error.status === 401) {
    // 재로그인 안내
  } else if (error.code === 'VERSION_CONFLICT') {
    // 상세 재조회 후 사용자 확인
  } else if (error.status === 422) {
    // error.fields를 폼 필드 오류로 표시
  } else {
    // error.message와 필요 시 requestId 안내
  }
}
```

403은 승인/권한/CSRF 원인을 구별합니다. 429는 Retry-After 이후 재시도하고, 서버 오류는 retryable을 확인합니다. 비멱등 요청을 무조건 자동 재시도하지 않습니다.

