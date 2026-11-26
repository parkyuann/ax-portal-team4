# Spring 연동 ASK 검색·준비 API

현재 dev의 `HttpNlpSearchClient`와 `HttpNlpKnowledgeClient`가 호출하는 NLP 내부 API다. 변경 범위는 `nlp/`이며 Spring·프런트·공통 Compose·DB 마이그레이션은 수정하지 않는다.

## 검색

`POST /internal/ask/search`

```json
{
  "businessId": "1",
  "question": "사용자 질문",
  "examples": [{"intentId": "3", "question": "현재 등록 예시"}],
  "allowedDocumentIds": ["12"]
}
```

```json
{
  "intents": [{"intentId": "3", "score": 0.82}],
  "passages": [{"documentId": "12", "indexVersionId": "41", "page": 3, "chunkNo": 1, "excerpt": "구절", "score": 0.71}],
  "modelVersion": "intfloat/multilingual-e5-small@614241f622f53c4eeff9890bdc4f31cfecc418b3",
  "contentVersion": "예시목록의 SHA-256"
}
```

숫자는 형식 설명용이다. 점수는 정답 확률이 아니다. `contentVersion`은 예시 목록의 식별값이며 문서·Q&A 전체 버전이 아니다. dev의 Spring DTO는 추가 `indexVersionId`/`chunkNo`를 무시하고 기존 필드를 읽는다. 이 PR이 Spring의 정확한 인용 버전 후검증을 구현하는 것은 아니다.

- DB 의도·Q&A가 원본이다. NLP는 요청에 실린 의도ID와 예시 문장으로만 의도를 검색하고 Spring이 현재 대상/본문/화면을 해석한다.
- 문서는 허용ID 안에서 현재 사업·활성 파일·완료 색인·고정 모델을 확인한다. dev V1~V5에 없는 판 관리 테이블을 필수로 요구하지 않는다. 별도 통합 환경에 두 판 테이블이 모두 있으면 현재 판 제한도 적용한다. 일부만 있으면503으로 실패하며 범위를 넓혀 검색하지 않는다.
- 예시/문서 범위가 비거나 양의 점수가 없으면 해당 배열은 비어 있을 수 있다. 관련 없는 질문도 양의 점수로 후보가 나올 수 있다. 안정적인 미지원 거절은 미완료다.
- 개인정보 패턴은422, 모델·DB·캐시 재생성 실패는503이다. 장애를 빈 결과나 정상 답 없음으로 숨기지 않는다. 질문·DB접속 정보·예외본문을 응답/로그에 넣지 않는다.

## 준비와 재시작

`POST /internal/ask/prepare`

```json
{"businessId":"1","examples":[{"intentId":"3","question":"현재 등록 예시"}]}
```

응답은 `{"contentVersion":"64자리 소문자 SHA-256"}`다. `examples`는 변경분이 아닌 해당 검색 범위의 전체 활성 목록이며 빈 목록도 정상이다. SHA는 Python `json.dumps(rows, sort_keys=True, ensure_ascii=False)`의 UTF-8 바이트 기준이다. 호출자가 보낸 순서도 스냅샷의 일부다.

사업ID+스냅샷별 최대8개의 메모리 캐시를 사용한다. 준비된 임시 스냅샷이 자동 게시되는 구조가 아니며 다음 검색에 전달한 목록만 사용한다. 재시작 후 첫 검색은 요청의 전체 예시로 캐시를 복구하므로 Spring의 prepare 재호출은 필수가 아니다. 기동 시 지식 테이블을 직접 읽지 않는다.

## dev와의 경계

- 현재 dev의 DB 마이그레이션V1~V5와 기존 document-index 경로를 유지한다. 파일 교체 중에는 V5의 pending 파일 버전/해시를 확인해 색인을 저장한다.
- 자동 바로 답변은 Spring 설정이다. NLP 응답에 스위치를 추가하지 않는다. dev의 `ASK_NLP_ENABLED`를 켜야 Spring이 NLP를 호출하며 `ASK_DIRECT_ANSWERS_ENABLED=false`를 유지한 검수가 권장된다. 이 PR은 그 설정 파일을 바꾸지 않는다.
- dev의 후보/구절 기본 기준값은0.4, 읽기 제한 기본값은10초다. 과거 별도 검수의0.0/30초를 현재 dev 적용값으로 설명하지 않는다. 실제 유효값·운영 조정은 백엔드/운영 담당 영역이다.
- Q&A/의도 관리, 현재 예시 SHA의 Spring 후검증, 조건 Q&A·선택 후 신고·평가/통계/이전/문서판 UI는 이 PR의 구현 범위가 아니다. 미병합 관리자 API에 의존한 답변 검수 수집기도 제외했다.
- 현재 API는 내부 네트워크 접근을 전제로 한다. Spring의 선택적 서비스 토큰 전송과 NLP의 토큰 검증 구현은 별개이며 이 PR은 토큰 검증을 추가하지 않는다. 외부에 직접 노출하지 않는다.

## 검사와 실험

기존 표준 라이브러리 CI는 그대로 실행한다.

```sh
python -m unittest discover -s tests -v
```

검색의 선택 의존성이 없으면 해당 검사만 명시적으로 skip된다. 모델을 받지 않고 가짜 벡터/DB로 전체 검색 계약을 검사하려면 별도 환경에서 설치한다.

```sh
python -m pip install -r requirements-search-tests.txt
python -m unittest discover -s tests -v
```

FastAPI/uvicorn이 있는 기존 NLP 실행 환경에서는 `PYTHONPATH=. python tests/verify_ask_http_contract.py`로 HTTP 오류/응답 계약을 검사한다. 단위·모의 HTTP 통과를 실제 모델·실제 Spring·운영 Mac 인수로 바꾸어 보고하지 않는다.

`NLP_SUPPLIES_EXPANSION_ENABLED`는 기본false인 실험 전용 스위치다. 품목+요청행동·현재 예시의 유일한 비품 의도 근거가 있을 때만 보조 점수를 사용한다. 원 질문/비품 외 점수/문서 검색 벡터는 유지하며 새 의도ID를 만들지 않는다. 독립 평가·사람 검수 전 기본 활성화를 권장하지 않는다. 내부 전략 버전과 모델/예시 버전의 의미를 혼합하지 않는다.

품목·앵커 표현·행동 정규식·검색 확장 문구는 [설정 파일](ask_lab/config/supplies_expansion.json)에서 관리한다. 코드의 고정 목록을 수정할 필요 없이 `NLP_SUPPLIES_EXPANSION_CONFIG`로 외부 JSON 경로를 지정할 수 있다. 컨테이너에서는 해당 파일을 읽기 전용으로 마운트하고 컨테이너 내부 경로를 지정한다. 기본 설정은 ask_lab 패키지와 함께 이미지에 포함된다. 설정은 활성화 시 읽고 프로세스에서 유지하므로 변경 후 NLP를 재시작한다. 비활성화 상태에서는 설정을 읽지 않으며, 활성화 상태의 파일 누락·형식 오류·잘못된 정규식은 시작 오류로 처리한다.

점수 분포 진단 도구는 `python tools/measure_ask_scope_scores.py --business-id 1 --input fixtures/ask_scope_probes.json`으로 실행한다. 입력 JSON은 `group`(supported/unsupported), `expectedIntentKey`(지원 질문의 현재 의도 키, 미지원이면 null), `question`을 가진 배열이다. 제공 파일은 합성 개발 예시이며 사업의 현재 시드에 맞는 별도 입력을 사용한다. 존재하지 않는 의도 키는 HTTP 요청 전에 입력 오류로 알리며 질문·의도 키·집계 분모를 코드에 고정하지 않는다.

`tests/verify_ask_http_contract.py`는 FastAPI/uvicorn 등 NLP 런타임 의존성이 필요한 수동 검사다. 표준 라이브러리만 사용하는 CI의 `unittest discover`에는 포함하지 않는다. 검사 이름 변경이나 공통 CI 의존성 추가는 하지 않는다.

`tools/compare_current_intent_methods.py`, `compare_example_augmentation.py`, `measure_ask_scope_scores.py`는 명시한 검수DB/평가 입력을 사용하는 진단 도구다. 입력/DB 예시를 수정하지 않는다. `measure_spring_ask.py`는 demo 인증의 검수 질문 로그를 생성하며 운영 Mac을 실제 사용하지 않으면 운영 성능으로 부르지 않는다. 더미 원본·보호 평가·모델·개인 실행 자료는 PR에 넣지 않는다.

### 포털 실제 응답과 바로 답 검수

`tools/replay_portal_evaluation.py collect`는 루프백의 격리 데모 서버에서 `question,expected_intent` 평가 CSV를 실제 ASK01로 재생한다. `--url`, `--business`, `--email`, `--name`, `--input`, `--output`, `--setting`을 지정한다. `--review-output`을 추가하면 바로 응답한 문항의 검수 CSV를 만든다. 개발용 합성 질문만 사용한다. 요청은 검수 DB에 질문 로그를 생성한다.

동일 입력을 기준값 설정별로 실행하고 결과의 `inputSha256`이 일치하는지 확인한다. `autoIntentCases / regularCases`는 바로 응답한 비율이다. `autoQaAnswers`는 그중 등록 Q&A로 응답한 수다. `autoIntentMatches`는 제공 의도 라벨과의 일치 수다. 실제 답변 검수는 관측 JSON의 답변·구절·쪽을 확인해 생성된 CSV의 `correct` 열에 `YES`, `NO` 또는 빈 칸을 기입한다. `score --observation … --review …`는 검수 완료 건과 미검수 건을 포함한 분모를 반환한다.

관리자 물어보기 관리의 평가 탭은 `POST /api/admin/ask-evaluation`에 질문을 순차 요청한다. 응답에는 상위 의도와 점수, 가장 높은 문서 구절 점수, 현재 설정값이 있다. 평가 요청은 질문 로그를 생성하지 않는다. 화면에서 바꾼 값은 수집 결과의 응답 유형을 비교하는 데 쓰고, 배포 시 바로 답 기준은 `ASK_ANSWER_THRESHOLD` 환경변수에서 설정한다.

후보 선택은 질문 당시의 구절 좌표를 다시 확인한다. 현재 색인에 남아 있는 구절에는 PDF 파일 세대가 함께 반환된다. 문서 판 묶음에서 검색 범위는 시행일이 도래한 가장 최근 판을 기준으로 정한다. 해당 판이 비활성이거나 색인되지 않은 경우 이전 판으로 자동 전환하지 않는다.
