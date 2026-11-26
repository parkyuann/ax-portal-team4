# NLP 핵심 모듈

현재 dev의 Spring 검색/prepare 클라이언트에 대응하는 내부 API와 선택적 검색 검사는 [ASK_API.md](ASK_API.md)를 참고한다. 이 변경은 NLP 디렉터리에 한정하며 백엔드·프런트·공통 설정과 별도 관리자 기능을 포함하지 않는다.

NLP 담당자가 개발한 의도 분류·PDF 구절 검색·후보 선택 후 등록 대상 확인 모듈이다.
팀에는 **코드, 독립 테스트, 의존성, 연계 경계, 검증 요약**만 공유한다. 더미 원본·PDF·
검수 질문·과거 실행 결과·생성 색인·모델은 NLP 담당자의 로컬에 보존한다.

기준은 [공식 IT Lab AX 프로젝트 명세서](https://likelion.notion.site/IT-Lab-AX-3fb44860a4f480be843cc52f611a3d67?pvs=143)다.
F10·F15·F16·F22의 로컬 구현이며, F17·F18·F26의 실제 서버/관리 연계는 남아 있다.
생성형 LLM·개인 상태 조회·업무 대행은 추가하지 않았다.

## 다른 직무에서 확인할 내용

- 백엔드: [INTEGRATION.md](INTEGRATION.md)의 입력 자료·허용 범위·반환 종류·오류·미확정 계약.
- 프론트/UI·UX: Q&A 참고 자료·관련 구절·후보·보류·오류를 구분한다. 검색 점수는 정답 확률이 아니다.
- 클라우드: 로컬 무료 E5 모델 캐시·의존성·실행 경로를 연계해야 한다. 현재 Compose에는 NLP가 연결되지 않았다.

## 코드와 테스트

- `ask_lab/audit.py`, `baseline.py`: CSV/연결 검사와 키워드 기준선.
- `embedding.py`, `calibration.py`: 고정 E5 분류·후보/답 없음 기준값 비교 및 오류/분모 보존.
- `documents.py`: 쪽별 추출·분할·E5 구절 색인/검색과 출처 보존.
- `index_api.py`, `index_job.py`: PDF 색인 접수·상태 조회, 해시·크기 검증과 V3 트랜잭션 저장.
- `document_search_db.py`: 서버가 허용한 문서의 현재 활성 색인에서 정확 코사인 검색.
- `local_flow.py`: 후보 선택 후 QA/DOC/SCREEN 확인, 범위/버전 검사, 조건 미검수 분기 보류.
- `tests/`: 기본 단위 테스트70개와 선택적 PostgreSQL·Spring 검수 스크립트. `tests/fixtures/catalog.json`은 테스트만을 위해 만든 작은 가짜 자료다.
  테스트 실행 중 임시 CSV/가짜 PDF 바이트를 생성하며 프로젝트 더미팩·실제 PDF·저장 색인·모델이 필요 없다.

저장소의 `nlp/`에서 실행한다.

```powershell
python -m unittest discover -s tests -v
```

기본 검사/테스트는 Python 표준 라이브러리만 사용한다. 모델은 requirements-embedding.txt,
PDF 추출은 requirements-documents.txt가 필요하다. 관련 라이선스·이식 한계는
[DEPENDENCIES.md](DEPENDENCIES.md), 실제 실행과 미완료 구분은 [VALIDATION.md](VALIDATION.md)를 따른다.

색인 HTTP 서비스는 `requirements-index-api.txt`를 설치한 환경에서 별도로 실행한다.
색인 재시도 회귀 검사는 같은 환경에서 `PYTHONPATH=.`를 설정하고
`python tests/verify_index_retry.py`로 실행한다. 모델·DB 대신 테스트 실행기를 사용하며,
실제 로컬 HTTP로 두 접수·조회 경로와 404 응답도 확인한다.
경로·DB 접속·포털 호출 계약은 [INTEGRATION.md](INTEGRATION.md)에 있다.
실제 DB와 Spring 검수는 [VALIDATION.md](VALIDATION.md)의 11/11 실행 절차를 따른다.

NLP 담당자는 별도로 보관한 실제 경로를 명시해 개발 자료를 검사·평가한다.

```powershell
python -m ask_lab audit --pack <로컬_더미팩_경로> --output artifacts/my-audit-001
python -m ask_lab baseline --pack <로컬_더미팩_경로> --output artifacts/my-keyword-001
python -m ask_lab fetch-model --cache .model_cache
python -m ask_lab embedding --pack <로컬_더미팩_경로> --cache .model_cache --device cpu --output artifacts/my-e5-001
python -m ask_lab.documents extract --pack <로컬_더미팩_경로> --output artifacts/my-extract-001
python -m ask_lab.documents index --extraction artifacts/my-extract-001 --cache .model_cache --device cpu --output artifacts/my-index-001
```

꺾쇠 안은 NLP 담당자가 실제 경로로 바꾼다. 팀원이 프로젝트 자료를 별도로 받지 않은
상태에서 실행 가능한 예시 데이터 경로가 있다고 가정하지 않는다. 출력은 새 폴더에
기록하고 과거 증적을 덮어쓰지 않는다. `calibrate`/`validate-gate`에는 로컬 goldset과
verification.json 및 고정 선택 파일이 별도로 필요하다. 검색/평가는 네트워크 다운로드를 하지 않는다.

Codex로 코드·테스트·문서 작성을 지원받았다. 실제 사람 리뷰·CI 통과나 포털 연동 완료를
주장하지 않는다. 운영환경 검증은 사용자 지정 범위 제외·미검증으로 남긴다.

## 선택적으로 실행하는 조건 연결 실험

`ExactConditionRules(rule_file)`를 `LocalQuestionFlow(..., condition_resolver=...)`에
명시적으로 전달한 경우에만 문장 전체가 검수 표현과 일치하는지 확인한다. 기본값은
None이므로 기존 출장/경비 일괄 보류를 유지한다. E5 후보 검색 이후의 연결 실험이며,
새 생성형 LLM·부분 문자열 매칭·유사 표현 자동 해석·조건 기본값은 추가하지 않았다.
규칙은 조건·요청 항목·자료 버전/인용·QA 해시를 별도로 묶는다. 원문/권한/규칙 변경은
검증 오류로 처리하고, 등록하지 않은 표현은 보류한다. 규칙/개발 질문은 NLP 담당자
로컬에서 별도 관리하며 모델 학습/검색 예시에 넣지 않는다. 운영/HTTP 정책 승인이 아니다.

후속 `ComposedConditionRules(rule_file)`는 명시한 문자열 구성요소의 유한 조합만
확장한다. 각 조합은 여전히 문장 전체 일치이며 부정/미상/새 단어를 자동 해석하지 않는다.
조합 개수와 중복 규칙 충돌을 제한하고 기존 근거·권한 검사를 그대로 적용한다.
기존 ExactConditionRules와 기본 비활성 동작은 유지한다.

후보 순위 결합은 NLP 담당자의 별도 로컬 진단으로 유지한다. 공식 고정 회귀에서
기존 E5 성공3건을 잃고1건만 회복했으므로 기본 검색에 채택하지 않았으며,
이번 최소 공유 후보에서도 결합 모듈과 전용 테스트를 제외한다. 로컬에 해당 파일이
남아 있어도 제공되는 기본 기능으로 해석하지 않는다. 결과와 한계는 [VALIDATION.md](VALIDATION.md)를 따른다.

### 11/2 잔여 검수 보완 — 2026-11-03 로컬 변경

`ReviewedConditionRules(rule_file)`는 별도로 검수한 문장 전체에만 보류 사유를 붙인다.
`ReviewedLocalQuestionFlow(catalog, ranker_factory, resolver)`를 명시적으로 선택하면,
등록된 전체 표현은 조건·자료 해시·허용 범위를 검증한 참고 자료로 먼저 반환한다.
설정된 규칙에서 의도를 읽으며 평가 라벨로 후보를 삽입하거나 점수를 만들지 않는다.
미등록 표현은 기존 E5 후보 선택 흐름으로 넘긴다. 기존 LocalQuestionFlow의 기본값은 유지한다.

이 선택적 클래스의 begin은 CANDIDATES 외에 QA_REFERENCE/DOCUMENT_REFERENCES를
바로 반환할 수 있다. 직접 참고 결과에는 score/confidence/ticket/logId를 만들지 않는다.
소비자는 상태별로 분기해야 하며 기존 HTTP AskResult와 자동 호환되는 구현은 아니다.
실제 규칙 파일은 NLP 담당자의 로컬 버전 자료로 관리한다. 합성 테스트만으로 실제
자료/운영 정책이 배포됐다고 보고하지 않는다. 새 부정 파서·조건 기본값·LLM은 없다.
