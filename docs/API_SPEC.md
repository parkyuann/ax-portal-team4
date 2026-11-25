# IT Lab AX 포털 API 명세서

버전 **0.8.1** · 수정일 **2026-11-11** · 상태 **계약 초안**

0.8.1 변경: 가입 승인 권한 범위를 정리했습니다. 가입 신청에 배정된 영역(areaIds)을 담습니다. 신청자가 입력하지 않고 사전등록 정보에서 복사하며, 승인은 신청에 적힌 조직·영역을 확인하는 행위입니다. 조직 범위 리더는 자기 조직의 신청을, 영역 범위 리더는 배정 영역이 모두 자신의 담당 영역이고 소속 조직이 같은 신청을 승인·거절할 수 있습니다. 조직 범위 리더는 해당 조직의 리더까지 역할을 부여할 수 있습니다. 가입 승인·거절은 권한 검사를 상태·버전 검사보다 먼저 수행합니다.

0.8.0 변경: 문서 파일 교체(DOC06)·삭제(DOC07)·파일 제거(DOC08)를 추가했습니다. 잘못 등록한 파일을 바로잡을 방법이 비활성화뿐이어서 생긴 보완입니다. 내용 개정은 기존대로 새 문서 등록 + 기존 문서 비활성화를 사용하고, 교체는 같은 내용을 바로잡는 경우, 삭제는 아직 참조가 없는 문서를 없애는 경우, 파일 제거는 참조가 있어도 내용만 지워야 하는 경우로 구분합니다. 1.3절 오류 표에 본문에서 이미 쓰이던 코드를 반영했습니다.

0.7.0 변경: 별도 회원가입 화면과 AUTH12·AUTH13 계약을 폐기했습니다. 이메일·이름으로 DB 사전등록 정보를 조회하고 최초 로그인에서 가입 승인 요청을 자동 생성합니다. 기존 ACTIVE 계정은 승인 완료 상태, PENDING은 승인 대기, REJECTED는 거절·재신청 화면으로 이동합니다. 소속·역할·상태를 FE에서 지정하지 않습니다. 본래 운영 인증은 Google 로그인이며 데모는 이메일·이름을 사용합니다. 백엔드 구현은 별도 작업입니다.

0.4.0 변경: W01·W02용 가입 신청 조회·조직 선택·거절·재신청 계약을 추가했습니다. 사용자 요청에 따른 설계 확장이며 공식 명세 F01·F02의 로그인·승인 대기를 보완합니다. 서버는 아직 구현되지 않았고, 프론트엔드 호출 계약을 정의한 상태입니다. REJECTED는 INACTIVE(이용 중지)와 별개입니다.

웹 포털의 인증, 사용자, 과정, 할 일, 문서, 물어보기 및 외부 연동 API를 정의합니다. 요청·응답 형식과 권한, 오류 처리 및 업무 규칙을 설명합니다.

[API 사용 가이드](API_USAGE.md)

## 목차

- 1. 공통 규칙
- 2. 인증 Auth
- 3. 사용자 Users
- 4. 사업·분류 Lists
- 5. 과정 Courses
- 6. 템플릿 Templates
- 7. 할 일 Tasks
- 8. 홈·처리 기록 Home
- 9. 가져오기·내보내기 Import / Export
- 10. 문서 Documents
- 11. 물어보기 Ask
- 12. 지식 관리 Knowledge
- 13. 공휴일·감사·토큰 Operations
- 14. 외부 연동 Integration
- 15. 공통 모델
- 16. 업무 규칙
- 17. 미확정 계약

## 1. 공통 규칙

### 1.1 경로·타입·응답

- 외부 경로 = BASE_PATH + 아래에 표기한 /api 경로. /api를 두 번 붙이지 않습니다. 예: BASE_PATH=/portal → /portal/api/me. BASE_PATH는 빈 문자열도 허용하고 FE asset/router·프록시·인증 callback에 동일 적용.
- JSON UTF-8, 필드 camelCase. ID는 내부 DB 형태와 관계없이 불투명한 string. CSV 가져오기는 snake_case 열 이름을 사용하고 API DTO에서 변환합니다.
- DB bigint ID는 손실 없는 10진수 문자열로 직렬화합니다. JavaScript Number로 변환하지 않습니다. B-1/C-1/T-1 등은 문서 설명용 가상 ID입니다. DB의 NULL 목록(tags·shift_reasons·changes·errors·warnings)은 API에서 빈 배열로 정규화합니다.
- date = YYYY-MM-DD, 시각 = RFC3339 오프셋 포함(예: 2026-10-29T09:30:00+09:00). 마감/주기는 KST의 날짜 타입; null은 마감 없음/값 없음. 표시 날짜를 UTC 변환해 하루 이동시키지 않음.
- 성공은 DTO를 직접 반환하며 `{ data: ... }`로 감싸지 않습니다. 목록은 `Page<T>`. 201 생성, 200 조회/변경/액션, 204는 본문 없음. 파일·302 redirect는 JSON envelope 예외.
- PATCH는 누락=유지, 명시 null=허용 필드만 해제. 정의되지 않은 필드/잘못된 enum은 422. writable 필드는 각 Write/Patch 모델만 허용하며 서버 계산값·id·권한 값을 일반 쓰기에서 받지 않음.
- query page=1, size=20(최대100), q=공백 제거 후 최대200자, sort=필드:asc|desc. 목록별 허용 sort: 과정 startDate/endDate/name/updatedAt, 할 일 dueDate/updatedAt, 기록 createdAt. 기본 할 일 dueDate:asc(null 마지막), 과정 updatedAt:desc, 기록 createdAt:desc; 동일 값은 id 보조 정렬.
- from/to 날짜 필터는 양 끝 포함·from≤to. TSK 목록은 dueDate, HOM/로그는 createdAt KST 날짜 기준; 시각 필터인 연동 INT02만 RFC3339. 목록 허용 deadlineState는 OVERDUE/DUE_SOON/WITHIN_7_DAYS/NORMAL/NO_DUE.
- businessId는 보안 권한이 아니라 필터. 서버는 사용자/역할/조직/영역/사업 범위를 교차 검사. 클라이언트가 바꿔도 범위 확대 불가.
- 요청/응답 X-Request-Id로 문제 추적. 일반 본문/검색 로그에 비밀값 저장 금지. ID 예시 B-1/C-1/T-1은 가상.
- 제안 문자열 길이: 이름/제목200, code/key100, 메모/답변/해결 설명5000, 이메일254, 예시 질문1000. 공백만 있는 필수 문자열 거부. 잠정 제한값은 17절을 따릅니다.

### 1.2 인증·권한·CSRF

브라우저는 HttpOnly·Secure·SameSite=Lax 세션 쿠키를 사용하는 제안입니다. FE에 세션 비밀 토큰을 반환하거나 localStorage에 보관하지 않습니다. /auth/config는 세션에 연결된 CSRF 토큰을 반환하고 FE는 로그인·회원가입을 포함한 상태 변경에 X-CSRF-Token을 보냅니다. 로그인·회원가입 성공 시 세션 ID를 교체합니다. 세션은 마지막 요청 후 4시간, 로그인 후 최대 12시간이 지나면 만료되며, 만료된 세션 쿠키로 보낸 요청은 401 SESSION_EXPIRED, 세션 쿠키 없이 보낸 요청은 401 UNAUTHENTICATED입니다(운영 측 질의응답 기준). 동일 출처 프록시를 기본으로 하고 교차 출처라면 허용 origin과 credentials를 명시합니다.

| 주체                       | 조회                                                    | 쓰기                                                                                                        |
| -------------------------- | ------------------------------------------------------- | ----------------------------------------------------------------------------------------------------------- |
| PENDING                    | /me, /auth/config·logout                                | 업무 API403 APPROVAL_REQUIRED                                                                               |
| PENDING/REJECTED 가입 신청 | /me/application, /me/application/org-units(거절 상태만) | REJECTED 본인의 /me/application/reapply만 허용. 업무 API는403 APPROVAL_REQUIRED                             |
| 담당자 ASSIGNEE            | 배정 과정, 담당 영역(허용 정책상 전체 영역 열람 가능)   | 자기 담당 할 일 완료/취소만                                                                                 |
| 리더 LEADER / ORG_UNIT     | 해당 조직 과정·할 일                                    | 해당 조직 완료 건 확인, 해당 조직 신청자 승인·거절. 담당자와 해당 조직 리더까지 역할 부여                   |
| 리더 LEADER / AREA         | 모든 조직 중 지정 영역의 할 일                          | 지정 영역 확인, 본인 소속 조직의 신청자 승인·거절. 배정 영역이 모두 자기 담당 영역일 때, 담당자 역할만 부여 |
| 관리자 ADMIN               | 전체                                                    | 설정·과정·템플릿·사용자·토큰·문서·지식 관리                                                                 |
| 서비스 토큰 READ           | integration 경로 중 허용 사업만                         | 일반 API/완료/관리자 API 호출 불가                                                                          |

한 사람의 여러 역할은 서로 다른 roleAssignmentId로 관리합니다. 공개 조직은 모든 리더에게 조회만 허용하고 처리 확인 권한은 해당 조직 리더/관리자에게만 있습니다. 화면 숨김과 별개로 모든 서버 요청/파일 다운로드에서 검사합니다. 열람 전용 VIEWER는 활성화된 환경에서만 사용하며 쓰기 요청은 허용하지 않습니다. 영역 범위 리더의 가입 처리는 본인이 소속된 조직 단위의 신청자로 한정하며, 신청에 배정된 영역이 모두 자신의 담당 영역일 때만 허용합니다(#65). 가입 승인·거절은 권한 검사를 상태·버전 검사보다 먼저 수행해, 범위 밖 요청에는 대상 상태와 관계없이 403을 반환합니다.

### 1.3 오류·동시성·재시도

오류 형식:

```json
{
  "error": {
    "code": "VALIDATION_ERROR",
    "message": "입력값을 확인해 주세요.",
    "fields": [
      {
        "field": "endDate",
        "code": "DATE_ORDER",
        "message": "종료일은 시작일 이후여야 합니다."
      }
    ],
    "requestId": "req-example",
    "retryable": false
  }
}
```

| HTTP    | 코드 예                                                                                                                                                                                                                                                                                                                            | FE 처리                                                                           |
| ------- | ---------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- | --------------------------------------------------------------------------------- |
| 400     | INVALID_QUERY, INVALID_CURSOR                                                                                                                                                                                                                                                                                                      | 검색/요청 조건 수정                                                               |
| 401     | UNAUTHENTICATED, SESSION_EXPIRED, TOKEN_REVOKED, WRONG_AUTH_TYPE, EMPLOYEE_NOT_FOUND                                                                                                                                                                                                                                               | 세션 재로그인 또는 서비스 토큰 교체. EMPLOYEE_NOT_FOUND는 사전등록 정보 없음 안내 |
| 403     | FORBIDDEN, APPROVAL_REQUIRED, USER_INACTIVE, CSRF_INVALID                                                                                                                                                                                                                                                                          | 권한/승인 안내; 재시도 반복 금지                                                  |
| 404     | NOT_FOUND, APPLICATION_NOT_FOUND                                                                                                                                                                                                                                                                                                   | 삭제/접근 불가 안내                                                               |
| 409     | VERSION_CONFLICT, ALREADY_COMPLETED, ALREADY_APPROVED, ALREADY_REVIEWED, INVALID_TASK_STATE, INVALID_USER_STATE, INVALID_APPLICATION_STATE, NOT_FILE_DOCUMENT, DOCUMENT_IN_USE, EXTERNAL_KEY_EXISTS, PREVIEW_STALE, IMPORT_STATE_CONFLICT, IDEMPOTENCY_KEY_REUSED, REQUEST_IN_PROGRESS, HOLIDAY_ALREADY_EXISTS, HOLIDAY_NOT_MANUAL | 최신값 재조회 후 재확인                                                           |
| 413     | FILE_TOO_LARGE                                                                                                                                                                                                                                                                                                                     | 파일 제한 안내                                                                    |
| 415     | UNSUPPORTED_MEDIA_TYPE                                                                                                                                                                                                                                                                                                             | CSV/PDF/JSON 형식 안내                                                            |
| 422     | VALIDATION_ERROR, PERSONAL_DATA_DETECTED, IMPORT_HAS_ERRORS                                                                                                                                                                                                                                                                        | 필드/행/민감정보 안내                                                             |
| 429     | RATE_LIMITED                                                                                                                                                                                                                                                                                                                       | Retry-After 이후 재시도                                                           |
| 502/503 | HOLIDAY_PROVIDER_UNAVAILABLE, HOLIDAY_PROVIDER_NOT_CONFIGURED, INDEX_UPDATE_FAILED, SERVICE_UNAVAILABLE                                                                                                                                                                                                                            | retryable 및 서버 상태에 따라 재시도                                              |
| 500     | INTERNAL_ERROR                                                                                                                                                                                                                                                                                                                     | requestId 안내, 내부 예외·스택 숨김                                               |

각 endpoint에 별도 표시가 없어도 인증401/권한403/조회404/입력422/서버500이 적용됩니다. 존재 여부를 숨겨야 하는 리소스의 404 적용 범위는 17절을 따릅니다.

수정 모델 version은 정수≥1. 충돌 시409 및 error.fields에 현재 version만 제공(권한 허용 범위), FE가 최신 리소스 재조회. 완료/취소/단건 확인/일괄 확인/가져오기 apply는 Idempotency-Key(UUID 권장, 최대128자)를 필수로 제안합니다. 사용자+경로+키를 유일 키로 저장하고 요청 해시를 대조하며 24시간 결과 보존; 같은 키 다른 본문409 IDEMPOTENCY_KEY_REUSED, 진행 중409 REQUEST_IN_PROGRESS. 동시 요청은 DB 조건부 갱신으로 한 건만 상태 전이. FE는 전송한 액션 재시도에 같은 키를 쓰고 새 사용자 액션은 새 키를 만듭니다. 단건 액션의 멱등성 적용 상태는 17절을 따릅니다.

```json
{
  "items": [],
  "page": 1,
  "size": 20,
  "totalElements": 0,
  "totalPages": 0
}
```

`Page<T>`의 items는 T[], 나머지는 non-negative integer(단 page≥1,size≥1). 임의 대량 rows를 한 응답에 반환하지 않습니다.

## 2. 인증 Auth

### GET /api/auth/config

- **API ID:** AUTH01
- **방식:** HTTP API

| 항목      | 계약                              |
| --------- | --------------------------------- |
| 인증·권한 | 공개                              |
| 요청      | 없음                              |
| 성공 응답 | 200 {mode:DEMO, csrfToken:string} |

비밀값 반환 금지. 로그인 폼 표시는 이 API의 성공을 전제하지 않습니다. 실제 로그인·회원가입 전 CSRF 값을 조회합니다.

### POST /api/auth/login

- **API ID:** AUTH11
- **방식:** HTTP API

| 항목      | 계약                        |
| --------- | --------------------------- |
| 인증·권한 | 공개+CSRF                   |
| 요청      | {email:string, name:string} |
| 성공 응답 | 200 UserContext + 세션 쿠키 |

데모 전용이며 AUTH_MODE=demo에서만 활성화합니다. 입력 이메일(최대254자)·이름(공백 제거 후1~200자)을 서버의 사전등록 사용자/인사 DB와 대조합니다. 일치 정보가 없으면401 EMPLOYEE_NOT_FOUND로 거부하며 입력만으로 임의 계정을 만들지 않습니다.

- 최초 진입: 일치한 DB 정보의 이름·이메일·조직·배정 영역·신청 역할을 복사하여 포털 계정(PENDING, roles=[])과 최초 가입 신청·감사 로그를 한 트랜잭션으로 생성하고 UserContext를 반환합니다. UI는 GET /me/application으로 자동 채워진 정보를 표시합니다.
- 기존 ACTIVE+역할 보유: 동일 계정 세션을 발급합니다. FE는 현재 사업에 유효한 활성 역할이 있으면 업무 화면으로 이동합니다(#75). 업무 화면 내부 데이터 API 연동은 별도입니다.
- 기존 PENDING: 기존 신청을 반환하며 중복 생성하지 않습니다. 새 신청·신청 시각 변경·중복 알림이 없어야 합니다.
- 기존 REJECTED: 거절 상태와 사유를 보존합니다. 로그인으로 재신청하지 않으며 AUTH10을 통한 명시적 재신청만 허용합니다.
- INACTIVE는403 USER_INACTIVE. ACTIVE이나 역할 미지정이면 업무 진입 없이 역할 배정 대기를 표시합니다.

동시 최초 로그인은 서버의 이메일 유일 제약·트랜잭션으로 계정과 신청을 한 번만 생성하고 동일한 최신 계정 상태를 반환해야 합니다. 과도한 요청429 RATE_LIMITED. FE가 조직·역할·승인 상태·비밀번호를 보내면422. 이름·이메일은 소유 증명이 아니므로 운영 인증으로 사용하지 않습니다. AUTH12(직접 가입)·AUTH13(공개 조직 목록)은 폐기·ID 예약이며 FE에서 호출하지 않습니다.

### POST /api/auth/logout

- **API ID:** AUTH05
- **방식:** HTTP API

| 항목      | 계약      |
| --------- | --------- |
| 인증·권한 | 세션+CSRF |
| 요청      | {}        |
| 성공 응답 | 204       |

서버 세션 폐기·쿠키 삭제. 이미 만료된 세션도 204.

### GET /api/me

- **API ID:** AUTH06
- **방식:** HTTP API

| 항목      | 계약              |
| --------- | ----------------- |
| 인증·권한 | 로그인(대기 포함) |
| 요청      | 없음              |
| 성공 응답 | 200 UserContext   |

PENDING은 본인 상태 조회만 가능. 활성 역할은 roleAssignmentId로 구별.

### PATCH /api/me/context

- **API ID:** AUTH07
- **방식:** HTTP API

| 항목      | 계약                                 |
| --------- | ------------------------------------ |
| 인증·권한 | 활성 세션+CSRF                       |
| 요청      | {businessId:ID, roleAssignmentId:ID} |
| 성공 응답 | 200 UserContext                      |

본인에게 허용된 사업/역할만. 컨텍스트는 세션에 저장하되 각 요청 사업 필터와 다시 대조. 변경 후 FE 캐시 초기화.

## 3. 사용자 Users

### GET /api/users

- **API ID:** USR01
- **방식:** HTTP API

| 항목      | 계약                                            |
| --------- | ----------------------------------------------- |
| 인증·권한 | 관리자/범위 리더                                |
| 요청      | query status?,q?,orgUnitId?,areaId?,page?,size? |
| 성공 응답 | 200 `Page<User>`                                |

리더에게 허용된 승인·조회 범위만. 관리자 화면이 아닌 리더 승인 화면에서도 사용.

### GET /api/users/{userId}

- **API ID:** USR02
- **방식:** HTTP API

| 항목      | 계약             |
| --------- | ---------------- |
| 인증·권한 | 관리자/범위 리더 |
| 요청      | path userId:ID   |
| 성공 응답 | 200 User         |

열람 범위 서버 검사. 부적절한 개인정보 필드 제외.

### POST /api/users/{userId}/approve

- **API ID:** USR03
- **방식:** HTTP API

| 항목      | 계약                                                                         |
| --------- | ---------------------------------------------------------------------------- |
| 인증·권한 | 관리자/범위 리더+CSRF                                                        |
| 요청      | {roles:RoleAssignmentInput[], orgUnitId:ID\|null, areaIds:ID[], version:int} |
| 성공 응답 | 200 User                                                                     |

승인은 신청에 적힌 조직·영역을 확인하는 행위입니다. 요청의 orgUnitId·areaIds가 신청 값과 다르면 422 VALIDATION_ERROR. 조직 리더는 자기 조직의 신청자를 승인하며 담당자와 해당 조직 리더까지 역할을 부여할 수 있습니다. 영역 리더는 본인 소속 조직의 신청자만, 배정 영역이 모두 자신의 담당 영역일 때 담당자 역할로만 승인할 수 있습니다. 관리자가 아니면 관리자 역할을 부여할 수 없고, 역할 범위는 ORG_UNIT과 신청 조직으로 강제하며 어긋나면 422 VALIDATION_ERROR. 권한 검사를 상태·버전 검사보다 먼저 수행하므로 범위 밖은 403 FORBIDDEN이며, 권한이 있을 때만 이미 승인·버전 충돌 409를 반환합니다. 승인 감사 로그.

### PATCH /api/admin/users/{userId}

- **API ID:** USR04
- **방식:** HTTP API

| 항목      | 계약                                                                                                      |
| --------- | --------------------------------------------------------------------------------------------------------- |
| 인증·권한 | 관리자+CSRF                                                                                               |
| 요청      | {status?:ACTIVE\|INACTIVE, orgUnitId?:ID\|null, areaIds?:ID[], roles?:RoleAssignmentInput[], version:int} |
| 성공 응답 | 200 User                                                                                                  |

복수 역할/리더 범위 설정. 역할 임의 상승 차단 및 변경 로그. 리더는 이 API 사용 불가.

### POST /api/users/{userId}/reject

- **API ID:** USR05
- **방식:** HTTP API

| 항목      | 계약                                               |
| --------- | -------------------------------------------------- |
| 인증·권한 | 관리자 또는 해당 조직/영역의 승인 권한 리더 + CSRF |
| 요청      | {reason:string, version:int}                       |
| 성공 응답 | 200 SignupApplication                              |

PENDING만 REJECTED로 전이. 리더는 기존 승인과 동일하게 자기 범위의 담당자 신청만 거절할 수 있습니다. 범위 밖 403, 빈 사유/2000자 초과 422 VALIDATION_ERROR, 상태·버전 충돌 409 VERSION_CONFLICT 또는 INVALID_APPLICATION_STATE. 요청 전체가 성공할 때만 상태·처리자·처리 시각·거절 사유·버전 증가·감사 로그를 한 트랜잭션으로 저장합니다. 역할·권한을 부여하지 않습니다. 원문 신청과 기존 처리 이력은 보존합니다. 이 API의 관리 화면은 이번 W01·W02 구현 범위가 아닙니다.

### GET /api/me/application

- **API ID:** AUTH08
- **방식:** HTTP API
- **관련 요구:** F01·F02, W02 가입 대기·거절. 거절·재신청은 팀 설계 확장.

| 항목      | 계약                                                          |
| --------- | ------------------------------------------------------------- |
| 인증·권한 | 로그인 세션. PENDING/REJECTED 본인만 조회. userId를 받지 않음 |
| 요청      | 없음                                                          |
| 성공 응답 | 200 SignupApplication                                         |

최신 가입 신청 한 건만 반환. 신청 없음404 APPLICATION_NOT_FOUND. 상태가 바뀌었다면 클라이언트는 /me를 다시 조회하여 표시를 갱신합니다. 처리 사유는 해당 신청자·허용된 승인자만 조회합니다. 인증401, 접근 범위403. 캐시 금지.

### GET /api/me/application/org-units

- **API ID:** AUTH09
- **방식:** 폐기

| 항목      | 계약                               |
| --------- | ---------------------------------- |
| 인증·권한 | REJECTED 본인 세션                 |
| 요청      | 없음                               |
| 성공 응답 | 200 {items:[{id:ID, name:string}]} |

재신청 가능한 활성 조직의 식별자·이름만 반환합니다. 업무 데이터·구성원 목록은 반환하지 않습니다. 목록에 있다는 사실이 역할이나 업무 접근 권한을 부여하지 않습니다. 서버 정책으로 선택 가능한 범위를 제한하며 POST에서도 재검사합니다. 상태 불일치409 INVALID_APPLICATION_STATE.

### POST /api/me/application/reapply

- **API ID:** AUTH10
- **방식:** HTTP API

| 항목      | 계약                                   |
| --------- | -------------------------------------- |
| 인증·권한 | REJECTED 본인 세션 + CSRF              |
| 요청      | {version:int}                          |
| 성공 응답 | 200 SignupApplication (status=PENDING) |

본인 최신 신청을 기준으로 REJECTED→PENDING 전이. userId·이메일·조직·영역·역할·승인 상태를 입력받지 않습니다. 조직과 영역은 사전등록에서 복사하며, 소속이 잘못된 경우는 인사·관리자가 사전등록을 고쳐야 합니다. 요청 역할은 기존 신청의 ASSIGNEE를 유지하며 다른 역할 부여는 관리자가 담당합니다. INACTIVE는 재신청 불가 403 USER_INACTIVE. 버전 충돌 409 VERSION_CONFLICT, 이미 재신청/승인된 상태409 INVALID_APPLICATION_STATE. 현재 신청 버전 비교와 상태 전이·새 신청 기록·감사 로그 저장은 원자적으로 처리해 중복 클릭/동시 요청에 한 번만 성공합니다. 기존 신청·거절 기록은 삭제하지 않고 새 신청 시각을 저장합니다. 응답 후에도 업무 화면은 접근 불가하며 /me로 상태를 다시 조회합니다. 서버는 응답 유실 후 중복 재요청을409로 반환하고 클라이언트는 상태 재조회로 복구합니다.

### SignupApplication

```text
status:PENDING|REJECTED
orgUnit:{id:ID,name:string}|null
areaIds:ID[]
requestedRole:ASSIGNEE
appliedAt:RFC3339
reviewedAt:RFC3339|null
rejectionReason:string|null
version:int
```

PENDING은 reviewedAt/rejectionReason=null. REJECTED는 둘 다 필수. 적용 전 서버·DB·권한 검증 구현 및 테스트가 필요합니다. 프론트엔드는 이 값을 임의 생성하거나 INACTIVE를 거절로 해석하지 않습니다. areaIds는 사전등록에서 복사한 배정 영역이며 신청자가 입력하지 않습니다. 사전등록에 영역이 없으면 빈 배열이고, 그 경우 영역 범위 리더는 범위를 판정할 수 없어 관리자와 해당 조직의 조직 리더만 처리합니다.

## 4. 사업·분류 Lists

### GET /api/businesses

- **API ID:** LST01
- **방식:** HTTP API

| 항목      | 계약                   |
| --------- | ---------------------- |
| 인증·권한 | 활성 세션              |
| 요청      | 없음                   |
| 성공 응답 | 200 {items:Business[]} |

접근 가능한 사업만 반환.

### GET /api/lists/{kind}

- **API ID:** LST02
- **방식:** HTTP API

| 항목      | 계약                                                                     |
| --------- | ------------------------------------------------------------------------ |
| 인증·권한 | 활성 세션                                                                |
| 요청      | path kind=areas\|org-units\|document-types; query businessId:ID, active? |
| 성공 응답 | 200 {items:Lookup[]}                                                     |

분류를 하드코딩하지 않음. org-units에 isPublic, areas에 allowCrossAreaRead 포함.

### POST /api/admin/businesses

- **API ID:** LST03
- **방식:** HTTP API

| 항목      | 계약          |
| --------- | ------------- |
| 인증·권한 | 관리자+CSRF   |
| 요청      | BusinessWrite |
| 성공 응답 | 201 Business  |

쓰기 스키마는 15절 공통 모델 참조. 삭제 대신 active=false. 참조 중인 데이터의 사업 경계와 code 유일성을 검사합니다.

### PATCH /api/admin/businesses/{id}

- **API ID:** LST04
- **방식:** HTTP API

| 항목      | 계약                    |
| --------- | ----------------------- |
| 인증·권한 | 관리자+CSRF             |
| 요청      | BusinessPatch + version |
| 성공 응답 | 200 Business            |

쓰기 스키마는 15절 공통 모델 참조. 삭제 대신 active=false. 참조 중인 데이터의 사업 경계와 code 유일성을 검사합니다.

### POST /api/admin/lists/{kind}

- **API ID:** LST05
- **방식:** HTTP API

| 항목      | 계약        |
| --------- | ----------- |
| 인증·권한 | 관리자+CSRF |
| 요청      | LookupWrite |
| 성공 응답 | 201 Lookup  |

쓰기 스키마는 15절 공통 모델 참조. 삭제 대신 active=false. 참조 중인 데이터의 사업 경계와 code 유일성을 검사합니다.

### PATCH /api/admin/lists/{kind}/{id}

- **API ID:** LST06
- **방식:** HTTP API

| 항목      | 계약                  |
| --------- | --------------------- |
| 인증·권한 | 관리자+CSRF           |
| 요청      | LookupPatch + version |
| 성공 응답 | 200 Lookup            |

쓰기 스키마는 15절 공통 모델 참조. 삭제 대신 active=false. 참조 중인 데이터의 사업 경계와 code 유일성을 검사합니다.

## 5. 과정 Courses

### GET /api/courses

- **API ID:** CRS01
- **방식:** HTTP API

| 항목      | 계약                                                                                         |
| --------- | -------------------------------------------------------------------------------------------- |
| 인증·권한 | 활성 세션                                                                                    |
| 요청      | query businessId:ID,q?,orgUnitId?,areaId?,status?:UPCOMING\|ONGOING\|ENDED,page?,size?,sort? |
| 성공 응답 | 200 `Page<Course>`                                                                           |

권한 범위 내 과정; 외부 키는 시스템 전체에서 고유.

### GET /api/courses/{courseId}

- **API ID:** CRS02
- **방식:** HTTP API

| 항목      | 계약             |
| --------- | ---------------- |
| 인증·권한 | 범위 내 조회     |
| 요청      | path courseId:ID |
| 성공 응답 | 200 Course       |

ID 직접 접근도 검사. 공개 조직의 조회 허용과 수정/확인 권한은 분리.

### POST /api/admin/courses

- **API ID:** CRS03
- **방식:** HTTP API

| 항목      | 계약                                        |
| --------- | ------------------------------------------- |
| 인증·권한 | 관리자+CSRF                                 |
| 요청      | CourseWrite                                 |
| 성공 응답 | 201 {course:Course, generatedTaskCount:int} |

과정·월 주기 할 일 생성은 한 트랜잭션. 외부 키 충돌 409 EXTERNAL_KEY_EXISTS.

### PATCH /api/admin/courses/{courseId}

- **API ID:** CRS04
- **방식:** HTTP API

| 항목      | 계약                                                                    |
| --------- | ----------------------------------------------------------------------- |
| 인증·권한 | 관리자+CSRF                                                             |
| 요청      | CoursePatch + {version:int}                                             |
| 성공 응답 | 200 {course:Course, recalculatedCount:int, preservedCompletedCount:int} |

미완료 마감만 재계산·완료 유지·변경 이력. 반복 주기 증감 처리의 미확정 항목은 17절을 따릅니다.

## 6. 템플릿 Templates

### GET /api/admin/templates

- **API ID:** TPL01
- **방식:** HTTP API

| 항목      | 계약                                       |
| --------- | ------------------------------------------ |
| 인증·권한 | 관리자                                     |
| 요청      | query businessId:ID,q?,active?,page?,size? |
| 성공 응답 | 200 `Page<TaskTemplate>`                   |

관리자 템플릿 목록.

### GET /api/admin/templates/{id}

- **API ID:** TPL02
- **방식:** HTTP API

| 항목      | 계약             |
| --------- | ---------------- |
| 인증·권한 | 관리자           |
| 요청      | path id:ID       |
| 성공 응답 | 200 TaskTemplate |

수정 폼 초기값.

### POST /api/admin/templates

- **API ID:** TPL03
- **방식:** HTTP API

| 항목      | 계약             |
| --------- | ---------------- |
| 인증·권한 | 관리자+CSRF      |
| 요청      | TemplateWrite    |
| 성공 응답 | 201 TaskTemplate |

START/END/CYCLE_END/ALWAYS 기준. 업무 이름/문구는 관리자가 입력.

### PATCH /api/admin/templates/{id}

- **API ID:** TPL04
- **방식:** HTTP API

| 항목      | 계약                          |
| --------- | ----------------------------- |
| 인증·권한 | 관리자+CSRF                   |
| 요청      | TemplatePatch + {version:int} |
| 성공 응답 | 200 TaskTemplate              |

변경은 이후 등록하는 과정부터 반영하고, 이미 만든 할 일 중 미완료 건에도 이름, 영역(담당자 포함), 검토 필요, 문서, 마감 기준(offset)을 반영합니다(운영 Q&A 23). 완료된 할 일은 바꾸지 않습니다. 기준 종류(base)가 시작일 기준과 종료일 기준 사이에서 바뀌면 새 기준일부터 마감을 다시 계산하고, 월 주기 또는 상시 업무와 오가는 변경은 기존 할 일의 마감을 다시 계산하지 않습니다. 기존 과정에 일괄 적용하는 별도 API는 포함하지 않습니다.

## 7. 할 일 Tasks

### GET /api/tasks/my

- **API ID:** TSK01
- **방식:** HTTP API

| 항목      | 계약                                                                                                                                                 |
| --------- | ---------------------------------------------------------------------------------------------------------------------------------------------------- |
| 인증·권한 | 담당자                                                                                                                                               |
| 요청      | query businessId:ID,courseId?,status?:TODO\|DONE,deadlineState?,scope?:ASSIGNED_AREAS\|ALL_AREAS(기본 ASSIGNED_AREAS),q?,from?,to?,page?,size?,sort? |
| 성공 응답 | 200 `Page<Task>`                                                                                                                                     |

배정 과정과 담당 영역 기준. 담당 영역 외 열람은 별도 scope=ALL_AREAS 요청 시 서버 정책 재검사, 완료 권한 확대 없음.

### GET /api/courses/{courseId}/tasks

- **API ID:** TSK02
- **방식:** HTTP API

| 항목      | 계약                                       |
| --------- | ------------------------------------------ |
| 인증·권한 | 범위 내 조회                               |
| 요청      | query areaId?,status?,q?,page?,size?,sort? |
| 성공 응답 | 200 `Page<Task>`                           |

조회 범위 및 business 경계 검사. 마감 없는 ALWAYS 항목도 포함.

### GET /api/tasks/{taskId}

- **API ID:** TSK03
- **방식:** HTTP API

| 항목      | 계약                                  |
| --------- | ------------------------------------- |
| 인증·권한 | 범위 내 조회                          |
| 요청      | path taskId:ID                        |
| 성공 응답 | 200 {task:Task, logs:CompletionLog[]} |

삭제 없는 완료/취소/확인 이력과 원래 날짜·당김 사유 반환.

### POST /api/tasks/{taskId}/complete

- **API ID:** TSK04
- **방식:** HTTP API

| 항목      | 계약                                                      |
| --------- | --------------------------------------------------------- |
| 인증·권한 | 해당 담당자+CSRF                                          |
| 요청      | {memo:string, version:int}; header Idempotency-Key:string |
| 성공 응답 | 200 Task                                                  |

미완료에서만 완료 전이. 다른 요청 동시 완료 409 ALREADY_COMPLETED; 같은 키 재시도는 최초 응답 반환. 기록 1건.

### POST /api/tasks/{taskId}/cancel

- **API ID:** TSK05
- **방식:** HTTP API

| 항목      | 계약                                                      |
| --------- | --------------------------------------------------------- |
| 인증·권한 | 해당 담당자+CSRF                                          |
| 요청      | {memo:string, version:int}; header Idempotency-Key:string |
| 성공 응답 | 200 Task                                                  |

본인 담당 범위 내 취소 제안. 완료 취소 시 리더 확인 취소·취소 기록·새 일정 마감 재계산. 이미 미완료 409 INVALID_TASK_STATE.

2026-11-04 사용자 결정: Figma W05의 취소 사유를 계약에 포함합니다. `memo`는 필수 취소 사유이며 입력값 기준 최대 1,000자, 앞뒤 공백 제거 후 빈 값은 거부합니다. 서버도 동일하게 검증하고 CANCEL 이벤트의 `CompletionLog.memo`에 저장해야 합니다. 이전 완료 메모·REVIEW 기록은 삭제하지 않습니다. 프론트엔드 목업에 반영했으며 백엔드 수용·구현 및 통합 검증은 미완료입니다. 이 작업별 제한은 공통 메모 길이 제안보다 우선합니다.

### POST /api/tasks/{taskId}/review

- **API ID:** TSK06
- **방식:** HTTP API

| 항목      | 계약                                         |
| --------- | -------------------------------------------- |
| 인증·권한 | 확인 권한 리더/관리자+CSRF                   |
| 요청      | {version:int}; header Idempotency-Key:string |
| 성공 응답 | 200 Task                                     |

완료 및 needsReview=true 항목만. 이미 확인 409 ALREADY_REVIEWED. 전체 공개 조직은 타 리더 조회만 허용, 확인 금지.

## 8. 홈·처리 기록 Home

### GET /api/home/assignee

- **API ID:** HOM01
- **방식:** HTTP API

| 항목      | 계약                                                                                         |
| --------- | -------------------------------------------------------------------------------------------- |
| 인증·권한 | 담당자                                                                                       |
| 요청      | query businessId:ID                                                                          |
| 성공 응답 | 200 {counts:{overdue:int,dueSoon:int,dueWithin7Days:int,noDue:int}, courses:CourseSummary[]} |

할 일 전체는 TSK01로 페이지 조회; 카운트는 전체 허용 범위를 집계.

### GET /api/home/leader

- **API ID:** HOM02
- **방식:** HTTP API

| 항목      | 계약                                                                                                  |
| --------- | ----------------------------------------------------------------------------------------------------- |
| 인증·권한 | 리더/관리자                                                                                           |
| 요청      | query businessId:ID,orgUnitId?,areaId?,from?:date,to?:date                                            |
| 성공 응답 | 200 {counts:LeaderCounts,courseProgress:CourseProgress[],hasMore:boolean,weeklyOverdue:WeeklyPoint[]} |

기본 최근8주; 추이 정의는 주말 종료 시점 미완료·초과 건수 스냅샷 제안. 기간 최대52주·과정 진행률은 최대100개 및 hasMore로 별도 목록 유도.

### GET /api/completion-logs

- **API ID:** HOM03
- **방식:** HTTP API

| 항목      | 계약                                                                                                                |
| --------- | ------------------------------------------------------------------------------------------------------------------- |
| 인증·권한 | 리더/관리자                                                                                                         |
| 요청      | query businessId:ID,courseId?,action?:COMPLETE\|CANCEL\|REVIEW,reviewState?:PENDING\|REVIEWED,from?,to?,page?,size? |
| 성공 응답 | 200 `Page<CompletionLog>`                                                                                           |

서버 권한 범위 내 기록 피드. 최신순. reviewState는 COMPLETE 이력에만 적용하며, PENDING은 needsReview=true인 미확인 완료, REVIEWED는 확인된 완료입니다. 다른 action과 함께 지정하면 422로 거부하는 제안입니다.

### POST /api/tasks/reviews/bulk

- **API ID:** HOM04
- **방식:** HTTP API

| 항목      | 계약                                                                                |
| --------- | ----------------------------------------------------------------------------------- |
| 인증·권한 | 확인 권한 리더/관리자+CSRF                                                          |
| 요청      | {items:[{taskId:ID,version:int}]} (1~100); header Idempotency-Key:string            |
| 성공 응답 | 200 {results:[{taskId:ID,success:boolean,task:Task\|null,error:ErrorDetail\|null}]} |

각 항목은 TSK06과 동일하게 완료 및 needsReview=true를 검사. 항목별 권한·상태 확인, 부분 성공 허용; 실패 항목 코드 표시. 전체 요청 인증 실패 401/403. 이미 확인된 건 기록 추가하지 않음. 같은 키·본문 재전송은 최초 results 전체를 반환합니다. 실패 항목만 다시 처리하는 새 요청에는 새 키와 최신 version을 사용합니다.

## 9. 가져오기·내보내기 Import / Export

### POST /api/admin/courses/import?dryRun=true

- **API ID:** IMP01
- **방식:** HTTP API

| 항목      | 계약                                       |
| --------- | ------------------------------------------ |
| 인증·권한 | 관리자+CSRF                                |
| 요청      | multipart file:CSV (제안 최대10MB/10000행) |
| 성공 응답 | 201 ImportJob(PREVIEW)                     |

UTF-8 BOM·열 이름·가변 영역·세미콜론 공동 담당. 원본 포맷 보존; body businessId로 덮어쓰지 않음. 임시 파일/미리보기만 저장, 업무 데이터는 미변경.

### GET /api/admin/imports/{jobId}

- **API ID:** IMP02
- **방식:** HTTP API

| 항목      | 계약                                       |
| --------- | ------------------------------------------ |
| 인증·권한 | 관리자                                     |
| 요청      | query page?,size?,rowStatus?               |
| 성공 응답 | 200 {job:ImportJob,rows:`Page<ImportRow>`} |

본인 job 또는 관리자 정책 범위. 오류/경고 사유와 파일에 없는 과정은 별도 missingCoursesCount/조회 결과로 제공, 삭제 없음.

### POST /api/admin/imports/{jobId}/apply

- **API ID:** IMP03
- **방식:** HTTP API

| 항목      | 계약                                                             |
| --------- | ---------------------------------------------------------------- |
| 인증·권한 | 관리자+CSRF                                                      |
| 요청      | {skipErrorRows:boolean, previewRevision:string}; Idempotency-Key |
| 성공 응답 | 200 ImportJob(APPLIED)                                           |

오류 줄 있으면 skipErrorRows=true 필요. 미리보기 후 DB/설정 변경 시 409 PREVIEW_STALE. 적용 전 상태 재검증·원자 적용, 감사 로그1건+과정별 변경. 중복 apply는 기존 결과 반환.

### POST /api/admin/imports/{jobId}/cancel

- **API ID:** IMP04
- **방식:** HTTP API

| 항목      | 계약                     |
| --------- | ------------------------ |
| 인증·권한 | 관리자+CSRF              |
| 요청      | {}                       |
| 성공 응답 | 200 ImportJob(CANCELLED) |

PREVIEW만 취소; 취소 재요청 동일 결과. APPLIED는409, 되돌리기 아님.

### GET /api/admin/export

- **API ID:** IMP05
- **방식:** HTTP API

| 항목      | 계약                                                               |
| --------- | ------------------------------------------------------------------ |
| 인증·권한 | 관리자                                                             |
| 요청      | query kind:templates\|lists\|settings\|intents\|qa, businessId?:ID |
| 성공 응답 | 200 파일(정형 데이터)                                              |

제안 JSON 묶음 formatVersion=1 + kind + exportedAt + records. 원본 CSV 시드 입력 포맷은 그대로 지원. 비밀값·세션·토큰·개인정보 제외; Content-Disposition attachment.

### POST /api/admin/import?dryRun=true

- **API ID:** IMP06
- **방식:** HTTP API

| 항목      | 계약                                                               |
| --------- | ------------------------------------------------------------------ |
| 인증·권한 | 관리자+CSRF                                                        |
| 요청      | query kind:templates\|lists\|settings\|intents\|qa; multipart file |
| 성공 응답 | 201 ImportJob(PREVIEW)                                             |

CSV/JSON 또는 export 포맷 검증. 엔터티 key/code로 참조 재연결·중복 판정; 적용은 IMP03. kind별 상세 입력 스키마는 17절의 미확정 항목입니다.

Q&A의 `documentSha256`과 `page`, 문서 대상 의도의 `targetDocumentSha256`은 같은 사업에
미리 등록한 동일 PDF를 가리킵니다. 설정 파일에 PDF 바이트와 환경별 문서 ID가 포함되지 않습니다.
일치 PDF가 없거나 여러 개이면 미리보기에 행 오류를 표시합니다. Q&A 쪽을 지정했으면 대상 PDF의 색인과 쪽 범위를 확인합니다.
예전 Q&A 파일에 해시·쪽 필드가 빠져 있으면 기존 연결을 유지하고 두 값이 모두 `null`이면 연결을 해제합니다.
미리보기 이후 대상 문서가 바뀌면 다시 미리보기를 실행해야 합니다.

## 10. 문서 Documents

### GET /api/documents

- **API ID:** DOC01
- **방식:** HTTP API

| 항목      | 계약                                       |
| --------- | ------------------------------------------ |
| 인증·권한 | 활성 세션                                  |
| 요청      | query businessId:ID,q?,typeId?,page?,size? |
| 성공 응답 | 200 `Page<Document>`                       |

권한 사업 문서만. 비활성(active=false) 문서는 목록·상세·파일 열람·물어보기 검색에서 모두 제외합니다.

### GET /api/documents/{documentId}

- **API ID:** DOC02
- **방식:** HTTP API

| 항목      | 계약               |
| --------- | ------------------ |
| 인증·권한 | 범위 내 조회       |
| 요청      | path documentId:ID |
| 성공 응답 | 200 Document       |

파일 경로 직접 노출 금지.

### GET /api/documents/{documentId}/file

- **API ID:** DOC03
- **방식:** HTTP API

| 항목      | 계약                         |
| --------- | ---------------------------- |
| 인증·권한 | 범위 내 조회                 |
| 요청      | header Range?:bytes=...      |
| 성공 응답 | 200 application/pdf 또는 206 |

유효하지 않은 Range는 416. PDF byte range 지원·Content-Disposition inline, 사설 파일 직접 공개 금지. LINK 문서는 409 NOT_FILE_DOCUMENT; 외부 URL은 메타데이터에서 안전한 HTTPS 링크로 열기. DOC08로 파일이 제거된 문서는 404입니다.

### POST /api/admin/documents

- **API ID:** DOC04
- **방식:** HTTP API

| 항목      | 계약                                                                                                           |
| --------- | -------------------------------------------------------------------------------------------------------------- |
| 인증·권한 | 관리자+CSRF                                                                                                    |
| 요청      | multipart title:string,typeId:ID,businessId:ID,effectiveDate:date, sourceType:FILE\|LINK, file?:PDF,url?:HTTPS |
| 성공 응답 | 201 Document                                                                                                   |

FILE/LINK 중 해당 값 하나만 필수. PDF MIME+서명 검사, 최대20MB 제안. 색인은 QUEUED 후 비동기; 외부 URL 서버 임의 fetch 금지.

### PATCH /api/admin/documents/{documentId}

- **API ID:** DOC05
- **방식:** HTTP API

| 항목      | 계약                                                |
| --------- | --------------------------------------------------- |
| 인증·권한 | 관리자+CSRF                                         |
| 요청      | {title?,typeId?,effectiveDate?,active?,version:int} |
| 성공 응답 | 200 Document                                        |

메타데이터/비활성화 변경 및 감사 로그. 파일 교체는 DOC06을 사용하며, 문서 버전 관리 API는 포함하지 않습니다.

### PUT /api/admin/documents/{documentId}/file

- **API ID:** DOC06
- **방식:** HTTP API

| 항목      | 계약                            |
| --------- | ------------------------------- |
| 인증·권한 | 관리자+CSRF                     |
| 요청      | multipart file:PDF, version:int |
| 성공 응답 | 200 Document                    |

잘못 올린 파일이나 오타를 바로잡는 용도입니다. 제목·종류·시행일은 바꾸지 않으며, 내용이 개정된 문서는 교체가 아니라 DOC04로 새로 등록하고 기존 문서를 DOC05로 비활성화합니다. 시행일별 이력을 남기기 위해서입니다.

FILE 문서만 허용하고 LINK 문서는 409 NOT_FILE_DOCUMENT입니다. PDF MIME·서명 검사와 크기 제한은 DOC04와 같습니다. 버전 충돌은 409 VERSION_CONFLICT입니다.

파일과 색인은 세대로 함께 움직입니다. 교체하면 새 파일을 이전 파일과 다른 경로에 저장하고 색인 상태를 QUEUED로 되돌려 재색인을 요청합니다. 재색인 중에도 해당 문서는 물어보기 검색 범위에 남아 있으며, 검색과 파일 열람(DOC03) 모두 교체 전 판을 제공합니다. 새 색인이 READY가 되는 시점에 검색 대상과 열람 대상을 함께 새 판으로 바꾸고, 그 뒤에 이전 파일과 이전 색인(추출 본문 포함)을 삭제합니다. 두 판이 섞여 보이는 구간은 없습니다. 저장 경로 규칙은 CL05를 따릅니다.

색인에 실패하면 전환하지 않습니다. 검색과 열람 모두 이전 판으로 계속 동작하고, 교체하려던 파일은 지우지 않고 다음 시도를 위해 남겨 둡니다. 서버는 간격을 늘려가며 최대 2회까지 색인을 다시 요청합니다. 간격은 서버 설정값이며 기본값은 1분·5분입니다. 그래도 실패하면 상태를 FAILED로 두고 멈춥니다. 깨지거나 암호가 걸린 파일처럼 다시 시도해도 풀리지 않는 경우에는 관리자가 다른 파일로 DOC06을 호출하면 남아 있던 실패 파일을 대체하고 처음부터 진행합니다.

indexStatus는 마지막 색인 시도의 결과이고, 검색 가능 여부는 현재 색인이 있는지로 따로 판단합니다. 교체 색인이 실패해 indexStatus가 FAILED여도 이전 색인이 남아 있으면 그 문서는 계속 검색됩니다. 최초 색인이 실패한 경우에만 검색 대상에서 빠집니다.

교체한 파일은 전환이 끝나야 사용자에게 보입니다. 관리자 화면에서는 indexStatus로 "색인 갱신 중, 완료되면 반영됩니다"를 안내합니다. 교체 시각은 fileReplacedAt으로 제공해 "파일 수정됨(날짜)"을 표시할 수 있습니다.

감사 로그 DOCUMENT_FILE_REPLACE를 남깁니다. 이전·새 파일의 해시와 크기를 changes에 기록하며, 현재 감사 로그 엔티티가 changes를 매핑하지 않아 구현 시 추가가 필요합니다.

### DELETE /api/admin/documents/{documentId}

- **API ID:** DOC07
- **방식:** HTTP API

| 항목      | 계약                                                                         |
| --------- | ---------------------------------------------------------------------------- |
| 인증·권한 | 관리자+CSRF                                                                  |
| 요청      | path documentId:ID; query reason:PERSONAL_DATA\|WRONG_FILE\|DUPLICATE\|OTHER |
| 성공 응답 | 204                                                                          |

문서를 목록에서 내리는 일반적인 경우에는 DOC05의 active=false를 사용합니다. 삭제는 되돌릴 수 없고 참조가 하나라도 있으면 거부되므로, 등록 직후 아직 어디에서도 사용하지 않은 문서를 없앨 때만 쓸 수 있습니다. 이미 사용 중인 문서의 내용을 지워야 한다면 DOC08을 사용합니다.

삭제하면 문서 메타데이터, 추출된 본문·색인 결과, 저장된 파일을 모두 제거합니다. Q&A·의도·템플릿·할 일이 참조 중이면 409 DOCUMENT_IN_USE로 거부하고, fields에 참조 종류별로 한 항목씩 담습니다. Q&A·의도·템플릿은 이름을 최대 20건까지 함께 제공하고, 할 일은 템플릿에서 복사된 값이라 관리자가 정리할 수 없으므로 건수만 제공합니다.

이미 삭제된 문서를 포함해 존재하지 않는 id는 404입니다. reason은 필수이며 정해진 값 외에는 422입니다. 자유 입력을 받지 않는 이유는 삭제 사유에 개인정보가 들어가지 않게 하기 위해서입니다. 감사 로그 DOCUMENT_DELETE는 문서 ID와 reason만 남기며 제목·파일명·본문은 기록하지 않습니다.

운영 중인 서버에서는 즉시 제거되지만 정기 백업에는 보관 기간 동안 남아 있습니다. 백업까지 포함한 완전한 제거는 보관 기간이 지나야 완료되며, 보관 기간은 기본 14일이며 월 보관을 켜면 월 보관본에는 그 개월 수만큼 남습니다(배포 가이드 4.3절).

### DELETE /api/admin/documents/{documentId}/file

- **API ID:** DOC08
- **방식:** HTTP API

| 항목      | 계약                                                                         |
| --------- | ---------------------------------------------------------------------------- |
| 인증·권한 | 관리자+CSRF                                                                  |
| 요청      | path documentId:ID; query reason:PERSONAL_DATA\|WRONG_FILE\|DUPLICATE\|OTHER |
| 성공 응답 | 204                                                                          |

저장된 파일, 추출된 본문, 색인 결과를 모두 제거하고 색인 상태를 NONE으로 되돌립니다. 파일 이름에도 개인정보가 들어갈 수 있으므로 파일 경로·이름·크기·해시를 함께 비웁니다. 색인은 해당 문서의 모든 색인 실행과 구절을 지우고 현재 색인 참조를 비웁니다. 파일 교체(DOC06)가 진행 중이면 아직 전환되지 않은 새 파일과 그 색인도 함께 제거합니다. 참조가 있어도 호출할 수 있고 문서 행은 그대로 남아 목록과 상세에 계속 나타납니다. 제목이나 시행일에도 지워야 할 내용이 있다면 DOC05로 함께 수정합니다.

파일을 제거한 뒤 DOC03으로 파일을 요청하면 404입니다. LINK 문서의 409 NOT_FILE_DOCUMENT와 구분됩니다. LINK는 애초에 파일 문서가 아니고, 이쪽은 파일 문서였으나 내용이 제거된 상태입니다.

FILE 문서만 허용하고 LINK 문서는 409 NOT_FILE_DOCUMENT입니다. 이미 파일이 없는 문서에 다시 호출하면 204입니다. 되돌릴 수 없으며 다시 사용하려면 DOC06으로 파일을 새로 올립니다. reason 규칙은 DOC07과 같습니다. 감사 로그 DOCUMENT_FILE_PURGE는 문서 ID와 reason만 남깁니다. DOC07과 마찬가지로 정기 백업에는 보관 기간 동안 남아 있습니다.

## 11. 물어보기 Ask

### POST /api/ask

- **API ID:** ASK01
- **방식:** HTTP API

| 항목      | 계약                                      |
| --------- | ----------------------------------------- |
| 인증·권한 | 활성 세션+CSRF                            |
| 요청      | {businessId:ID, question:string(1~1000)}  |
| 성공 응답 | 200 AskResult; 422 PERSONAL_DATA_DETECTED |

로컬 분류·검색, Q&A/후보/문서/화면 경로/없음 분기. 개인정보 패턴은 저장 전 차단, 원문 로그 금지. 확신도 값은0~1; 검색/참조도 권한 필터.

### POST /api/ask/{logId}/selection

- **API ID:** ASK02
- **방식:** HTTP API

| 항목      | 계약             |
| --------- | ---------------- |
| 인증·권한 | 질문 작성자+CSRF |
| 요청      | {intentId:ID}    |
| 성공 응답 | 200 AskResult    |

서버가 해당 로그에 제공한 후보만 선택 가능. 다른 로그 접근 차단. 등록 답변 재검증 후 반환.

### POST /api/ask/{logId}/no-answer

- **API ID:** ASK03
- **방식:** HTTP API

| 항목      | 계약                      |
| --------- | ------------------------- |
| 인증·권한 | 질문 작성자+CSRF          |
| 요청      | {}                        |
| 성공 응답 | 200 {id:ID,noAnswer:true} |

중복 호출은 동일 결과, 새로운 질문 로그 생성 금지.

## 12. 지식 관리 Knowledge

### GET /api/admin/intents

- **API ID:** NLP01
- **방식:** HTTP API

| 항목      | 계약                               |
| --------- | ---------------------------------- |
| 인증·권한 | 관리자                             |
| 요청      | query businessId:ID,q?,page?,size? |
| 성공 응답 | 200 `Page<Intent>`                 |

targetType QA|DOC|SCREEN; SCREEN은 내부 허용 경로만.

### POST /api/admin/intents

- **API ID:** NLP02
- **방식:** HTTP API

| 항목      | 계약        |
| --------- | ----------- |
| 인증·권한 | 관리자+CSRF |
| 요청      | IntentWrite |
| 성공 응답 | 201 Intent  |

중복 key 409. targetType에 맞는 targetKey 검증.

### PATCH /api/admin/intents/{id}

- **API ID:** NLP03
- **방식:** HTTP API

| 항목      | 계약                        |
| --------- | --------------------------- |
| 인증·권한 | 관리자+CSRF                 |
| 요청      | IntentPatch + {version:int} |
| 성공 응답 | 200 Intent                  |

비활성화 포함; 변경 즉시 검색 갱신.

### GET /api/admin/intents/{id}/examples

- **API ID:** NLP04
- **방식:** HTTP API

| 항목      | 계약                      |
| --------- | ------------------------- |
| 인증·권한 | 관리자                    |
| 요청      | query page?,size?         |
| 성공 응답 | 200 `Page<IntentExample>` |

의도 예시 질문 목록.

### POST /api/admin/intents/{id}/examples

- **API ID:** NLP05
- **방식:** HTTP API

| 항목      | 계약                      |
| --------- | ------------------------- |
| 인증·권한 | 관리자+CSRF               |
| 요청      | {question:string(1~1000)} |
| 성공 응답 | 201 IntentExample         |

등록 성공은 검색 가능까지 반영된 상태; 인덱스 실패503 INDEX_UPDATE_FAILED, 성공으로 표시하지 않음.

### PATCH /api/admin/examples/{id}

- **API ID:** NLP06
- **방식:** HTTP API

| 항목      | 계약                                           |
| --------- | ---------------------------------------------- |
| 인증·권한 | 관리자+CSRF                                    |
| 요청      | {question?:string,active?:boolean,version:int} |
| 성공 응답 | 200 IntentExample                              |

물리 삭제 대신 비활성화·이력; 색인 즉시 갱신.

### GET /api/admin/qa

- **API ID:** NLP07
- **방식:** HTTP API

| 항목      | 계약                               |
| --------- | ---------------------------------- |
| 인증·권한 | 관리자                             |
| 요청      | query businessId:ID,q?,page?,size? |
| 성공 응답 | 200 `Page<QA>`                     |

지식 답변 목록.

### POST /api/admin/qa

- **API ID:** NLP08
- **방식:** HTTP API

| 항목      | 계약        |
| --------- | ----------- |
| 인증·권한 | 관리자+CSRF |
| 요청      | QAWrite     |
| 성공 응답 | 201 QA      |

근거 문서는 같은 사업/허용 범위 검증, 즉시 검색 반영.

### PATCH /api/admin/qa/{id}

- **API ID:** NLP09
- **방식:** HTTP API

| 항목      | 계약                    |
| --------- | ----------------------- |
| 인증·권한 | 관리자+CSRF             |
| 요청      | QAPatch + {version:int} |
| 성공 응답 | 200 QA                  |

수정/비활성화 및 감사 기록, 즉시 검색 반영.

### GET /api/admin/question-logs

- **API ID:** NLP10
- **방식:** HTTP API

| 항목      | 계약                                                             |
| --------- | ---------------------------------------------------------------- |
| 인증·권한 | 관리자                                                           |
| 요청      | query businessId:ID,noAnswer?,status?:OPEN\|RESOLVED,page?,size? |
| 성공 응답 | 200 `Page<QuestionLog>`                                          |

개인정보 차단 원문은 저장/반환하지 않음.

### PATCH /api/admin/question-logs/{id}

- **API ID:** NLP11
- **방식:** HTTP API

| 항목      | 계약                                                                      |
| --------- | ------------------------------------------------------------------------- |
| 인증·권한 | 관리자+CSRF                                                               |
| 요청      | {status:OPEN\|RESOLVED,resolution?:string,linkedIntentId?:ID,version:int} |
| 성공 응답 | 200 QuestionLog                                                           |

지식 보완은 NLP05/NLP08 호출 후 연결. 자동으로 질문을 학습 데이터에 넣지 않음.

## 13. 공휴일·감사·토큰 Operations

### GET /api/admin/holidays

- **API ID:** OPS01
- **방식:** HTTP API

| 항목      | 계약                                       |
| --------- | ------------------------------------------ |
| 인증·권한 | 관리자                                     |
| 요청      | query year:int(2000~2100),month?:int(1~12) |
| 성공 응답 | 200 {items:Holiday[]}                      |

API 및 수동 출처 표시.

### POST /api/admin/holidays

- **API ID:** OPS02
- **방식:** HTTP API

| 항목      | 계약                    |
| --------- | ----------------------- |
| 인증·권한 | 관리자+CSRF             |
| 요청      | {date:date,name:string} |
| 성공 응답 | 201 Holiday             |

회사 휴무일 수동 등록. 그 날짜에 이미 쉬는 날(공휴일 또는 회사 휴무일)이 있으면 409 HOLIDAY_ALREADY_EXISTS이며, `fields[0].message`에 겹치는 휴일 이름을 담습니다. 이 검사는 관리자 입력에만 적용하고, 자동 갱신은 회사 휴무일이 있는 날의 공휴일도 저장합니다(외부 데이터를 버리지 않기 위해서이며 마감 계산은 합집합이라 결과가 같습니다). 연도 범위(2000~2100) 밖이거나 이름이 비면 422. 감사 로그 HOLIDAY_CREATE(대상 ID는 날짜). 쉬는 날이 바뀌면 미완료 할 일 마감을 다시 계산합니다(마감 계산 구현 후 연결, #36).

### DELETE /api/admin/holidays/{id}

- **API ID:** OPS03
- **방식:** HTTP API

| 항목      | 계약        |
| --------- | ----------- |
| 인증·권한 | 관리자+CSRF |
| 요청      | path id:ID  |
| 성공 응답 | 204         |

수동 회사 휴무일만 제거하고 감사 로그 HOLIDAY_DELETE(대상 ID는 날짜)를 남깁니다. API로 받은 공휴일은 409 HOLIDAY_NOT_MANUAL, 없는 id는 404.

### POST /api/admin/holidays/refresh

- **API ID:** OPS04
- **방식:** HTTP API

| 항목      | 계약                                                                         |
| --------- | ---------------------------------------------------------------------------- |
| 인증·권한 | 관리자+CSRF                                                                  |
| 요청      | {year:int}                                                                   |
| 성공 응답 | 200 {added:int,updated:int,unchanged:int,removed:int,removalSkipped:boolean} |

서버 공휴일 API 갱신, 외부 실패는 502 HOLIDAY_PROVIDER_UNAVAILABLE(retryable=true), API 키 미설정은 외부를 호출하지 않고 503 HOLIDAY_PROVIDER_NOT_CONFIGURED(retryable=false)이며, 두 경우 모두 기존 데이터는 바꾸지 않습니다. 그 해의 API 공휴일을 제공 측 응답과 맞춰, 응답에 새로 생긴 것은 추가하고 응답에서 빠진 것(취소·날짜 변경)은 지웁니다(removed, 감사 로그 HOLIDAY_API_REMOVE, 대상 ID는 날짜, 처리자는 비워 시스템이 지운 것으로 표시하고 수동 갱신을 누른 관리자는 HOLIDAY_REFRESH에 남음). 회사 휴무일(MANUAL)은 지우지 않습니다. 응답이 비었거나 기존 API 공휴일의 절반 미만이면 제공 측 장애로 보고 삭제는 건너뛰고 추가만 하며 removalSkipped=true로 알립니다(화면 안내용). 날짜나 이름이 바뀐 공휴일은 removed 1 + added 1로 세므로 updated는 항상 0입니다. 감사 로그 HOLIDAY_REFRESH(대상 ID는 연도). 자동 주기는 서버 설정/스케줄러.

### GET /api/admin/audit-logs

- **API ID:** OPS05
- **방식:** HTTP API

| 항목      | 계약                                                                  |
| --------- | --------------------------------------------------------------------- |
| 인증·권한 | 관리자                                                                |
| 요청      | query businessId?,action?,targetType?,targetId?,from?,to?,page?,size? |
| 성공 응답 | 200 `Page<AuditLog>`                                                  |

토큰/비밀번호/원본 개인정보·웹훅 URL 로그 제외. append-only.

### GET /api/admin/api-clients

- **API ID:** OPS06
- **방식:** HTTP API

| 항목      | 계약                  |
| --------- | --------------------- |
| 인증·권한 | 관리자                |
| 요청      | query page?,size?     |
| 성공 응답 | 200 `Page<ApiClient>` |

원문/해시 모두 응답에서 제외.

### POST /api/admin/api-clients

- **API ID:** OPS07
- **방식:** HTTP API

| 항목      | 계약                                      |
| --------- | ----------------------------------------- |
| 인증·권한 | 관리자+CSRF                               |
| 요청      | {name:string,scope:READ,businessIds:ID[]} |
| 성공 응답 | 201 {client:ApiClient,token:string}       |

원문 이때만 표시, DB에는 해시만. Cache-Control no-store; 쓰기 scope 발급은 이번 필수 범위 제외. 토큰은 `axp_` + 256비트 난수(base64url), DB에는 SHA-256 해시. name 1~200자, businessIds 1개 이상(없는 사업은422). 감사 로그 API_CLIENT_CREATE에는 이름과 사업만 남기고 토큰·해시는 넣지 않음.

### DELETE /api/admin/api-clients/{id}

- **API ID:** OPS08
- **방식:** HTTP API

| 항목      | 계약        |
| --------- | ----------- |
| 인증·권한 | 관리자+CSRF |
| 요청      | path id:ID  |
| 성공 응답 | 204         |

폐기 처리, 기존 토큰 즉시401. 반복 폐기204. 행은 지우지 않고 revokedAt만 채움(호출 기록 보존). 감사 로그 API_CLIENT_REVOKE는 처음 폐기 때 한 번. 없는 id는404.

## 14. 외부 연동 Integration

### GET /api/integration/courses/{externalKey}/summary

- **API ID:** INT01
- **방식:** HTTP API

| 항목      | 계약                       |
| --------- | -------------------------- |
| 인증·권한 | 서비스 Bearer 전용         |
| 요청      | query businessId:ID (필수) |
| 성공 응답 | 200 IntegrationSummary     |

외부 키는 URL encode, 시스템 전체에서 고유하며 businessId는 토큰 허용 사업 확인용으로 필수. 사람 세션은401 WRONG_AUTH_TYPE, 토큰 없음·틀림은401 UNAUTHENTICATED, 폐기한 토큰은401 TOKEN_REVOKED. 토큰 허용 사업이 아니면 과정 존재 여부와 관계없이403, 허용 사업에 없는 과정은404. 이름/메모 제외. 호출마다 api_call_logs에 경로(쿼리 제외)와 응답 코드를 남기고 lastUsedAt을 갱신합니다(폐기한 토큰의401 포함, 없는 토큰은 대상이 없어 남기지 않음).

### GET /api/integration/courses/summary

- **API ID:** INT02
- **방식:** HTTP API

| 항목      | 계약                                                                  |
| --------- | --------------------------------------------------------------------- |
| 인증·권한 | 서비스 Bearer 전용                                                    |
| 요청      | query businessId:ID,from?:RFC3339,cursor?:string,limit?:int(1~100)    |
| 성공 응답 | 200 {items:IntegrationSummary[],nextCursor:string\|null,asOf:RFC3339} |

from은 lastActivityAt 변경 시각 포함 기준, 안정적(lastActivityAt,id) 커서. 서비스 토큰은 일반 API 접근 거부401 WRONG_AUTH_TYPE. 구체 경로 /summary를 동적 경로보다 먼저 등록. limit 기본값은 20이고, 형식이 틀린 businessId·from·cursor·limit는 INVALID_QUERY입니다.

## 15. 공통 모델

`ID`는 string, `date`는 YYYY-MM-DD, `RFC3339`는 오프셋을 포함한 시각입니다. `?`는 생략 가능, `|`는 대안 타입, `[]`는 배열입니다. Write는 기본값이 없는 필드가 필수이며 Patch는 version만 필수입니다. JSONValue는 JSON 값 전체를 뜻합니다.

### Business

```text
id:ID
 code:string
 name:string
 active:boolean
 order:int
 version:int
```

BusinessWrite=code,name,active?,order?; Patch는 code 제외 선택 필드+version. 활성 기본true, order기본0.

### Lookup

```text
id:ID
 businessId:ID
 code:string
 name:string
 active:boolean
 order:int
 version:int; 조직:isPublic:boolean; 영역:allowCrossAreaRead:boolean
```

LookupWrite=businessId,code,name,active?,order?,isPublic?(조직만),allowCrossAreaRead?(영역만). Patch는 businessId/code 제외. document-types도 같은 기본 필드.

### RoleAssignment

```text
id:ID
 role:ASSIGNEE|LEADER|ADMIN|VIEWER
 scopeType:ORG_UNIT|AREA|GLOBAL
 scopeId:ID|null
 businessId:ID|null
```

businessId는 응답 전용이며 역할의 소속 사업입니다. GLOBAL은 null이고 다른 범위는 소속 사업 ID입니다. Input은 id·businessId 제외(서버가 사업을 계산). ADMIN은 GLOBAL/null; LEADER는 ORG_UNIT/AREA+scopeId; ASSIGNEE는 ORG_UNIT+scopeId 제안. 담당 영역은 User.areaIds·과정 배정으로 검사. VIEWER는 활성화된 환경에서만 사용합니다.

### User

```text
id:ID
name:string
email:string
status:PENDING|REJECTED|ACTIVE|INACTIVE
orgUnitId:ID|null
areaIds:ID[]
roles:RoleAssignment[]
version:int
```

CSV 역할 값은 API enum으로 변환합니다. PENDING roles=[] 허용.

### UserContext

```text
user:User
 availableBusinesses:Business[]
 activeBusinessId:ID|null
 activeRoleAssignmentId:ID|null
 permissions:string[]
```

permissions 예: course:read, task:complete, task:review, user:approve. FE 표시용이며 서버 권한 대체 아님.

### Course

```text
id:ID
businessId:ID
externalKey:string
name:string
startDate:date
endDate:date
capacity:int
lengthType:LONG|SHORT
orgUnitId:ID
assignees:AssigneeGroup[]
version:int
updatedAt:RFC3339
lastImportedAt:RFC3339|null
```

CourseWrite=businessId,externalKey,name,startDate,endDate,capacity,lengthType?,orgUnitId,assignees. AssigneeGroup={areaId:ID,userIds:ID[]}. capacity≥0,startDate≤endDate. 담당 누락은빈배열, 공동 담당 허용; 입력 user는 활성·허용 범위 검사. lengthType은 생략할 수 있고 보내도 무시한다(CoursePatch도 같다). 서버가 시작일과 종료일을 포함한 달력 일수가 180일 이상이면 LONG, 미만이면 SHORT로 정해 응답한다(운영 측 질의응답 42번). 기간 변경으로 구분이 바뀌면 미완료 할 일은 새 구분의 offset으로 마감을 다시 계산하고 완료 건은 유지한다.

### CoursePatch

```text
name?:string
startDate?:date
endDate?:date
capacity?:int
lengthType?:LONG|SHORT
orgUnitId?:ID
assignees?:AssigneeGroup[]
version:int
```

businessId/externalKey 변경 제외. assignees 지정 시 전체 영역 배정 스냅샷 교체; 생략 유지. 한 배열 내 areaId 중복422.

### TaskTemplate

```text
id:ID
businessId:ID
key:string
name:string
stage:string
areaId:ID
tags:string[]
base:START|END|CYCLE_END|ALWAYS
offset:int
offsetLong:int|null
offsetShort:int|null
performer:string|null
system:string|null
documentId:ID|null
needsReview:boolean
active:boolean
version:int
```

TemplateWrite=id/version 제외 나머지 필수(옵션 offsetLong/Short/documentId/performer/system은 null, tags는 [], active는 true 기본). TemplatePatch는 businessId/key 제외 선택 필드+version. performer/system은 최대 200자, stage는 최대 100자이며 명시 null로 해제 가능합니다. ALWAYS는 날짜null·offset0 및 조건별offset null 제안. 정수 offset 제한 -3660~3660 제안.

### Task

```text
id:ID
businessId:ID
courseId:ID
courseName:string
templateId:ID
templateName:string
title:string
areaId:ID
assigneeIds:ID[]
cycleNo:int
cycleStart:date|null
cycleEnd:date|null
baseDate:date|null
offset:int
rawDate:date|null
dueDate:date|null
shiftReasons:string[]
status:TODO|DONE
deadlineState:OVERDUE|DUE_SOON|WITHIN_7_DAYS|NORMAL|NO_DUE
needsReview:boolean
completedBy:ID|null
completedAt:RFC3339|null
reviewedBy:ID|null
reviewedAt:RFC3339|null
documentId:ID|null
version:int
updatedAt:RFC3339
permissions:{canComplete:boolean,canCancel:boolean,canReview:boolean}
```

title은 tasks.title이며 할 일 화면의 표시 기준입니다. 미완료 할 일은 템플릿 이름이 바뀌면 따라가고(운영 Q&A 23), 완료된 할 일은 바꾸지 않으므로 현재 템플릿 이름을 조인한 값인 templateName과 title이 다를 수 있습니다. needsReview/documentId/offset도 tasks에 복사한 값을 사용하며, 템플릿 변경은 미완료 할 일에만 반영합니다. assigneeIds는 task_assignees에서 조회합니다. cycleNo는 월주기1부터, 그외0. shiftReasons=SATURDAY/SUNDAY/PUBLIC_HOLIDAY/COMPANY_HOLIDAY 배열. 완료 시 deadlineState는 NORMAL(마감없음 NO_DUE); 완료 이력은 원 마감 스냅샷 보존. deadlineState/permissions는 요청 시점에 계산하는 DTO 필드입니다.

### CompletionLog

```text
id:ID
taskId:ID
courseId:ID
taskTitle:string
action:COMPLETE|CANCEL|REVIEW
actor:{id:ID,name:string}
createdAt:RFC3339
memo:string|null
rawDate:date|null
dueDate:date|null
reviewedAt:RFC3339|null
```

rawDate/dueDate는 completion_logs의 이벤트 스냅샷입니다. taskTitle은 tasks.title, actor는 actor_id로 users를 조인한 현재 이름이며 이름 변경 전 스냅샷을 보장하지 않습니다. reviewedAt은 로그 저장 컬럼이 아닌 파생값으로 COMPLETE 이벤트에만 적용하고 CANCEL/REVIEW 이벤트에는 null입니다. COMPLETE 이후 다음 CANCEL/COMPLETE 전까지의 REVIEW로 계산하며, 완료 취소 후에는 해당 완료의 현재 확인 상태를 null로 투영합니다. tasks.reviewed_at을 과거 모든 로그에 복사하지 않습니다. 이벤트는 할 일별 순서에 따라 완료 회차와 연결합니다. 원본 이력은 수정·삭제하지 않습니다.

### CourseSummary / CourseProgress

```text
CourseSummary={id:ID,name:string,total:int,done:int,overdue:int}; CourseProgress={courseId:ID,courseName:string,total:int,done:int,awaitingReview:int,progressRate:number(0~1)}
```

분모0이면 progressRate=0. LeaderCounts={total:int,done:int,overdue:int,dueSoon:int,awaitingReview:int}; WeeklyPoint={weekStart:date,weekEnd:date,overdue:int}. 카운트는 권한 필터 동일 적용.

### ImportJob

```text
id:ID
kind:COURSES|TEMPLATES|LISTS|SETTINGS|INTENTS|QA
status:PREVIEW|APPLIED|CANCELLED|EXPIRED
fileName:string
createdBy:ID
createdAt:RFC3339
expiresAt:RFC3339
previewRevision:string
counts:{added:int,changed:int,unchanged:int,error:int,warning:int}
missingCoursesCount:int
appliedAt:RFC3339|null
```

counts는 입력 행 기준,warning은 다른 분류와 중첩 가능. preview TTL24시간 제안, 만료 적용409. IMP02 rows는 별도 페이지 조회.

### ImportRow

```text
rowNumber:int|null
status:ADD|CHANGE|UNCHANGED|ERROR|MISSING
key:string|null
changes:[{field:string,before:JSONValue,after:JSONValue}]
errors:[{field:string,code:string,message:string}]
warnings:[{field:string,code:string,message:string}]
```

CSV 헤더 다음 첫 데이터 rowNumber=2. MISSING은 원본 파일에 행이 없으므로 rowNumber=null. 파일에 없는 기존 과정은 입력 행 counts에 합산하지 않고 IMP02의 rowStatus=MISSING 조회 시 별도 rows 반환(status=MISSING 확장) 및missingCoursesCount 표시.

### Document

```text
id:ID
businessId:ID
title:string
typeId:ID
effectiveDate:date
sourceType:FILE|LINK
url:string|null
fileName:string|null
fileSize:int|null
pageCount:int|null
indexStatus:NONE|QUEUED|PROCESSING|READY|NO_TEXT|FAILED
fileReplacedAt:RFC3339|null
fileRemovedAt:RFC3339|null
active:boolean
version:int
createdAt:RFC3339
```

파일 접근은 DOC03; 링크는 추출하지 않고 안내용. NO_TEXT 문서는 검색 제외. LINK 문서는 색인 대상이 아니라 indexStatus가 NONE입니다. indexStatus는 마지막 색인 시도의 결과이며 검색 가능 여부와 별개입니다. fileReplacedAt은 DOC06으로 파일을 교체한 시각이며 메타데이터만 수정한 경우에는 바뀌지 않습니다. 문서 버전 번호가 아니라 동시 수정용 version.

### Intent

```text
id:ID
businessId:ID
key:string
name:string
targetType:QA|DOC|SCREEN
targetKey:string
active:boolean
version:int
```

IntentWrite=id/version 제외, active기본true. Patch는 businessId/key 제외. targetKey는 QA일 때 같은 사업의 qa_key를 해석해 target_qa_id에 저장하고, DOC일 때 문서 ID 문자열을 해석해 target_document_id에 저장하며, SCREEN일 때 허용 내부 경로를 target_screen_path에 저장합니다. 읽기는 역변환합니다. 타입에 해당하는 대상 하나만 채우고 나머지 대상 컬럼은 null이어야 합니다. targetType 변경 시 새 targetKey를 함께 보내야 합니다. CSV의 문서 제목은 가져오기 단계에서만 같은 사업 문서 ID로 해석하며, 누락·동명이면 행 오류입니다. SCREEN 경로는 최대 500자입니다.

### IntentExample

```text
id:ID
intentId:ID
question:string
active:boolean
version:int
```

question 1~1000. 중복 예시는409.

### QA

```text
id:ID
businessId:ID
key:string
question:string
answer:string
documentId:ID|null
page:int|null
active:boolean
version:int
```

QAWrite=id/version 제외. question은 1~1000자. page는1이상·해당 문서 실제 쪽수 이하, 문서 없으면null. Patch는 businessId/key 제외 선택필드+version. DB의 qa_key/page_no를 API key/page로 매핑합니다.

### AskResult

```text
logId:ID
resultType:ANSWER|CANDIDATES|DOCUMENTS|SCREEN|NO_ANSWER
confidence:number(0~1)
intentId:ID|null
answer:{qaId:ID,text:string}|null
candidates:[{intentId:ID,name:string,score:number}]
citations:Citation[]
screenPath:string|null
```

항상 위 키 존재, 해당 없음은null/[]; 후보최대3. Citation={documentId:ID,title:string,page:int,excerpt:string}. SCREEN은외부 URL 금지;문서 결과는 answer없이 citations 제공. 1차 생성형 LLM 없음.

### QuestionLog

```text
id:ID
businessId:ID
question:string
resultType:ANSWER|CANDIDATES|DOCUMENTS|SCREEN|NO_ANSWER
intentId:ID|null
noAnswer:boolean
selectedIntentId:ID|null
status:OPEN|RESOLVED
resolution:string|null
linkedIntentId:ID|null
createdAt:RFC3339
version:int
```

DB result_type은 QA_ANSWER→ANSWER, DOCUMENT_EXCERPT→DOCUMENTS, SCREEN_LINK→SCREEN, CANDIDATES→CANDIDATES, NO_EVIDENCE→NO_ANSWER로 변환합니다. AskResult와 QuestionLog 모두 같은 API enum을 사용합니다. 민감정보 탐지 질문은 답하지 않고 422 PERSONAL_DATA_DETECTED로 반환합니다. 개인정보를 가린 질문만 result_type NO_EVIDENCE, no_answer=true로 질문 기록에 저장하며 원문은 저장하지 않습니다. PRIVACY_WARNING 결과 로그는 만들지 않습니다. 후보는 question_log_candidates.rank_no 순서로 최대 3개, score는 검색 점수이며 정답 확률이 아닙니다.

### Holiday

```text
id:ID
date:date
name:string
source:API|MANUAL
```

자동 갱신과 수동 회사휴무일 합집합으로 영업일 판정.

### AuditLog

```text
id:ID
businessId:ID|null
action:string
targetType:string
targetId:ID
actorId:ID|null
createdAt:RFC3339
changes:[{field:string,before:JSONValue,after:JSONValue}]
```

actorId=null은 시스템 작업입니다. 민감값 마스킹. DB changes=null은 API에서 []로 반환합니다. 삭제/수정 API 없음.

### ApiClient

```text
id:ID
name:string
scope:READ
businessIds:ID[]
createdBy:ID
createdAt:RFC3339
lastUsedAt:RFC3339|null
revokedAt:RFC3339|null
```

해시·토큰은 일반 응답 제외.

### IntegrationSummary

```text
externalKey:string
total:int
done:int
overdue:int
dueSoon:int
awaitingReview:int
nextDue:{title:string,dueDate:date,rawDate:date,shiftReason:string}|null
lastActivityAt:RFC3339
```

사람 이름·메모 제외. total·done·overdue·dueSoon·awaitingReview는 마감 없는 상시 업무를 뺀 건수(HOM01 과정별 진행과 같은 기준), overdue·dueSoon 경계는 TSK01 deadlineState와 같습니다. awaitingReview는 완료됐고 리더 확인이 필요하지만 아직 확인되지 않은 건수입니다. nextDue는 미완료이며 마감 있는 가장 빠른 항목(이미 지난 것 포함),없으면null. nextDue.shiftReason은 shiftReasons 코드(SATURDAY 등)를 쉼표로 이은 값이고 당기지 않았으면 빈 문자열입니다. 보관한 과정은 404입니다. nextDue.title은 tasks.title을 사용합니다. lastActivityAt은 DB 저장 컬럼이 아니므로 과정·할 일 변경 및 완료/취소/확인 이력의 최신 시각으로 계산합니다. 집계·커서가 관련 변경을 일관되게 반영해야 합니다.

### ErrorDetail

```text
code:string
message:string
fields:[{field:string,code:string,message:string}]
requestId:string
retryable:boolean
```

일반 오류는 {error:ErrorDetail}, bulk 항목은 error에 ErrorDetail|null.

## 16. 업무 규칙

- 생성: 사업 템플릿별 할 일; CYCLE_END는 주기별 생성, ALWAYS는 마감 없음. LONG/SHORT 개별 offset이 null이면 기본 offset.
- 마감: 기준일+달력 일수 offset 후 토·일·공휴일·회사휴무일이면 전 영업일로 계속 당김. 원래 날짜와 사유 반환.
- 월 주기: 시작일의 한 달 뒤 같은 날짜 전날, 없으면 다음 달 말일. 다음 주기는 직전 종료일+1. 마지막은 과정 종료일로 절단. 주기는 당기지 않고 할 일 마감만 당김.
- 일정 변경: 미완료 마감만 재계산, 완료 건 원 마감·처리 기록 유지. 취소하면 최신 일정 기준 마감 적용 및 리더 확인 취소.
- 가져오기: 사업+외부키 upsert·중복 생성 금지, 미배정 경고, 빠진 과정 삭제 금지, 오류 행 선택 제외. 가져오기·설정 이관은 감사 로그를 남깁니다.
- 권한: 조직1 리더의 조직2 접근 차단(공개 조회 예외), 영역2 리더의 영역1 확인 차단.
- 알림: 기한 지남 매 영업일, 임박 N영업일 해당일1회, 7일 안 마감 화면 표시. 수신자별 하루 묶음 및 중복키(대상,단계,수신자,날짜). 발송 기록·재시작 누락 실행 보충은 내부 scheduler/provider 책임이며 일반 사용자 발송 API 없음.
- NLP: 유료 외부 API 없음·로컬 실행, 등록 Q&A/검색 구절만 반환. 지식 저장 성공 응답 후 검색 즉시 반영, 스캔 PDF는 NO_TEXT·검색 제외.
- 자동 생성 문서/스키마: 제안 /api/docs 및 /api/openapi.json 모두 관리자 인증. 운영 프록시 우회 경로에도 동일 적용. 이 문서는 설계 계약이며 자동 생성 OpenAPI를 대체하지 않습니다.

## 17. 미확정 계약

아래 항목은 배포 환경의 API 설정·스키마와 함께 확인해야 합니다. 본문의 잠정값을 모든 환경에 동일하게 적용되는 값으로 간주하지 않습니다.

| 항목        | 현재 계약과 확인 사항                                                                                                                                                                                                                                                                                                  |
| ----------- | ---------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| 인증        | 현재 팀 계약은 DEMO입니다. 세션 만료 시간은 4시간/최대 12시간으로 정했습니다(1.2절). 교차 출처 허용·CSRF 갱신, 운영 Google 인증·이메일 소유 확인·가입 조직 공개 정책은 서버 구현 시 확정해야 합니다. DEMO는 서버에서 별도로 활성화하고 운영 인증과 구분합니다. Google Workspace 요구 제외는 운영 측 승인 미확인입니다. |
| 단건 멱등성 | 완료·취소·확인 요청에 Idempotency-Key를 전송합니다. 서버는 키가 있으면 같은 키와 본문의 재시도에 처음 응답을 돌려주고(사용자+경로+키, 24시간 보존), 키가 없으면 지금처럼 바로 처리합니다. 배포 API의 적용 여부는 확인 후 조정합니다.                                                                                                                                                                                        |
| 일정 변경   | 완료 기록은 유지합니다. 과정 기간 축소·재확장 시 미완료 주기의 비활성·복원 방식은 미확정입니다.                                                                                                                                                                                                                        |
| 배정 변경   | 과정 담당자 변경이 기존 할 일의 담당자에게 반영되는 범위와 완료 기록 보존 정책은 미확정입니다.                                                                                                                                                                                                                         |
| 공휴일·집계 | 공휴일 변경 시 기존 미완료 마감은 자동 재계산으로 확정되었습니다(운영 측 질의응답 공유본 2026-11-05 기준 25번 문항). 주별 초과 건수의 스냅샷 시점 및 진행률 분모는 미확정입니다.                                                                                                                                       |
| 가져오기    | kind별 상세 CSV/JSON 스키마·참조 매핑은 미확정입니다. 정의되지 않은 형식을 추측하여 전송하지 않습니다.                                                                                                                                                                                                                 |
| 제한값      | 문자열 길이, PDF 20MB, CSV **10M**B·1만 행, 미리보기·멱등 결과 24시간은 잠정값입니다.                                                                                                                                                                                                                                      |
| 오류·토큰   | 접근 불가 리소스의 404 적용 범위, 요청 속도 제한 및 서비스 토큰 만료 정책은 환경별로 확인해야 합니다.                                                                                                                                                                                                                  |
| 검색        | 분류 임계값과 SCREEN 허용 경로는 설정에 따릅니다. 후보는 최대 3개이며 검색 점수는 정답 확률이 아닙니다.                                                                                                                                                                                                                |

## 18. 알림함 Notifications

### GET /api/me/notifications

- **API ID:** NTF01

| 항목 | 계약 |
| --- | --- |
| 인증·권한 | 로그인 사용자(PENDING 제외). 본인 알림만 |
| 요청 | query `businessId?`, `unreadOnly?:boolean`(기본 false), `page?`(1부터, 기본 1), `size?`(기본 20, 최대 100) |
| 성공 응답 | 200 `NotificationPage` |
| 오류 | 400 `INVALID_QUERY`(page·size 범위, businessId 형식) |

- 정렬은 `createdAt:desc`, 같은 값은 id 내림차순입니다.
- `businessId`가 없으면 본인의 모든 알림을 반환합니다. 사업이 없는 알림도 이때만 포함됩니다.
- `unreadCount`는 `unreadOnly`와 무관하게 해당 범위(`businessId`)의 전체 안 읽은 건수입니다. 헤더 배지에 씁니다.

### POST /api/me/notifications/read

- **API ID:** NTF02

| 항목 | 계약 |
| --- | --- |
| 인증·권한 | 로그인 사용자(PENDING 제외) + CSRF. 본인 알림만 |
| 요청 | `{ids:ID[]}`(1~100개) 또는 `{all:true, businessId?:ID}` 중 하나 |
| 성공 응답 | 200 `{readCount:int}` |
| 오류 | 422 `VALIDATION_ERROR`(ids와 all을 둘 다 보냈거나 둘 다 없음, ids 개수·형식 오류) |

- 남의 id나 없는 id는 오류 없이 `readCount`에서 제외합니다(존재 여부를 숨깁니다).
- 이미 읽은 알림은 건너뜁니다. 같은 요청을 다시 보내면 `readCount`가 0이며 `Idempotency-Key`는 필요하지 않습니다.
- `all:true`에 `businessId`를 함께 보내면 그 사업의 안 읽은 알림만 처리합니다.

### 모델

```text
Notification
id:ID
businessId:ID|null
kind:APPROVED|ANNOUNCEMENT|DELEGATE|ASSIGNED
title:string
description:string|null
createdAt:RFC3339
read:boolean
target:{type:TASK|COURSE|DELEGATION, id:ID}|null

NotificationPage = Page<Notification> + unreadCount:int
```

### 알림이 만들어지는 시점

| kind | 생성 시점 | 받는 사람 | target |
| --- | --- | --- | --- |
| APPROVED | 리더가 완료된 할 일을 확인함(TSK06, HOM04 일괄 확인 포함) | 그 할 일을 완료한 사람. 본인이 확인한 경우는 제외 | TASK |
| ASSIGNED | 과정 등록·수정·가져오기로 과정 담당에 새로 배정됨 | 새 담당자. 과정 단위로 한 사람에 한 건이며, 배정한 본인은 제외 | COURSE |
| ANNOUNCEMENT, DELEGATE | 아직 만들어지지 않습니다. 기간 공지(F30)와 부재 대리(F31)가 구현될 때 사용합니다 | - | - |

- 마감 알림(`alerts`, 웹훅)은 별개 기능이며 알림함에 나타나지 않습니다.
