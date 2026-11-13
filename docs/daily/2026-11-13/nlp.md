# 2026-11-13 | NLP 개발 기록

- 작성자: NLP 담당 작업 기록 초안, 사람 검토 전
- 작업 브랜치: `feat/56-nlp-document-index-api`
- 관련 이슈 / PR: [#74](https://github.com/likelion-itlab-ax/ax-portal-team4/pull/74), 백엔드 연동 [#83](https://github.com/likelion-itlab-ax/ax-portal-team4/pull/83)
- 관련 요구사항 ID / 명세 절: F10·F15·F16·F17·F18·F22, 재시작 복구·서버 권한 검사

## 1. 오늘 작업한 내용

| 작업 | 상태 | 변경 파일 / 근거 |
|---|---|---|
| dev 병합 충돌 정리 | 진행 중, 커밋 문구 검토 대기 | `.env.example`의 NLP·백업 설정 보존 |
| 검수 환경변수 위치 정리 | 로컬 수정 완료 | 루트README·환경 예시에서 `nlp/VALIDATION.md`로 이동 |
| 접수 경로·메모리 작업 상태 설명 | 로컬 수정 완료 | `nlp/INTEGRATION.md`, `index_api.py` |
| 실패 재접수 변경 보존·검수 | 로컬 검수 완료 | `index_api.py`, `verify_index_retry.py` |
| 최신 Spring 수동 연동 재검수 | 로컬 검수 완료 | `verify_spring_index.py`, `nlp/VALIDATION.md` |

## 2. 검증 결과

- `python -m unittest discover -s nlp/tests -p 'test_*.py'`: 70개 통과.
- `PYTHONPATH=nlp python nlp/tests/verify_index_retry.py`: 7개 통과. 실제 HTTP와32개 동시 재시도 포함.
- 별도 Compose의 백엔드 PR #83 `063db05`, 실제 E5·V3로 `verify_spring_index.py`: 15개 항목 통과.
- `verify_postgres_search.py`: 실제 PostgreSQL 검색8개 항목 통과, fixture 롤백.
- 정상 PDF3쪽·3청크와 문자열 색인 ID 전달, 실패4종의0행 롤백, 비관리자403, 없는 작업404, 통신 장애503을 확인했다.
- 완료 후 NLP를 새 작업 저장소로 띄우면 이전 jobId는404였다. 재접수 결과 기존 색인을 재사용했고 색인1행·청크3행을 유지했다.
- 운영 Mac/Linux 성능·업로드·교체·활성 포인터·자동 스케줄러는 미검증이다.

## 3. 트러블슈팅

- Docker의 접근 불가 실행 소켓 때문에 기동이 실패했다. Desktop 종료 후 실행 소켓 폴더를 백업하고 재기동했다. DB·업로드 데이터는 보존했다. 재발 원인은 미확정이다.
- 첫 입력 오류 검수는400을 예상했으나 실제 공통 규약은422였다. API 문서·예외 처리 코드 확인 후 기대값을 수정하고 새 fixture로 재검수했다.
- 제한된 실행 환경의 HTTP 서버 기동 실패는 로컬 HTTP를 허용한 실행 환경에서 재검수했다.

## 4. 결정 및 공유 사항

- 신규 호출은 `/index`, `/jobs/{jobId}`를 사용한다. 기존 경로는 호출부 이관까지 호환 경로로 남긴다.
- NLP409·422가 포털에서 재시도 가능한503으로 변환되는 문제를 재현했다. 백엔드 후속 수정이 필요하다.
- NLP의READY와 문서 행·활성 포인터 갱신은 별도다. 재기동 자동 복구가 완료됐다고 보고하지 않는다.
- 별도 로컬 NL05 실험은 공식 일반Top-3가49/64에서54/64로 개선됐지만 기존60/64보다 낮았다. SCREEN 분기의 범위 밖 추가 통과도 있어 기본 정책 반영을 보류했다. 더미 CSV·원본 평가·기본 설정은 변경하지 않았다.
- 원격 PR·신규 CI는 로컬 변경 반영 전 상태다. 사람 검토 후 커밋·push·새 CI 확인이 남았다.

## 5. 다음 작업

- [ ] 커밋 문구·변경 최종 검토 후 PR #74 갱신 및 신규 CI 확인.
- [ ] NLP409·422 매핑 수정 후 회귀 확인.
- [ ] 업로드·교체·스케줄러 제공 시 실제 세대·해시·jobId 조건과 활성 판 전환 검수.
- [ ] NL05 의미 범위·조건별 참고 자료 연결 검수.

## 6. AI 활용 내역

- 도구 / 도움받은 범위: Codex의 충돌 정리·문서 수정·검수 코드·실행·기록 초안.
- 작성자가 확인한 내용: 사람의 최종 검토 전이다. AI의 실행 결과와 사람의 검토를 구분한다.
