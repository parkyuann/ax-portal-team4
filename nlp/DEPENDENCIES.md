# 실행 의존성·라이선스

| 용도 | 선택 | 확인한 선언 |
|---|---|---|
| 로컬 임베딩 | sentence-transformers 6.2.0 | Apache-2.0 |
| 쪽별 PDF 추출 | pypdf 6.10.0 | BSD-3-Clause |
| 색인 HTTP 계약·검증 | FastAPI 0.162.2, Pydantic 2.14.3 | MIT |
| 로컬 색인 HTTP 실행 | Uvicorn 0.54.0 | BSD-3-Clause |
| V3 트랜잭션 저장 | psycopg 및 psycopg-binary 3.3.8 | LGPL-3.0-only |
| 고정 모델 | intfloat/multilingual-e5-small | MIT, revision 614241f622f53c4eeff9890bdc4f31cfecc418b3 |

추가 이유는 로컬 문장/구절 임베딩과 쪽별 원문 추출이다. 1차 생성형 모델이나 유료
외부 API는 사용하지 않는다. 모델 가중치는 Git에 포함하지 않고 명시적 fetch-model로 준비한다.

Sentence Transformers의 전이 의존성에는 PyTorch·Transformers·NumPy 등이 있다.
선행 개발 환경의 설치 메타데이터는 별도 로컬 증적으로 보존했다. PyTorch/NumPy는
배포판 내 여러 라이선스를 포함할 수 있어 위 표를 전체 전이 의존성 법률 검토나
최종 제출 라이선스 목록으로 해석하면 안 된다. 실제 배포 환경을 정한 뒤 클라우드/NLP가
그 환경의 전체 의존성·고지문·플랫폼 lock을 확정해야 한다.

`requirements-embedding.txt`와 `requirements-documents.txt`는 직접 의존성만 고정한다.
Windows 개인 환경 lock·CUDA 버전 기록은 이 최소 공유 범위에서 제외했다. Mac/Linux
설치·운영 검증은 미완료다. 기본 테스트는 모델/PDF 패키지 없이 표준 라이브러리만 쓴다.
문서 CLI의 선택적 --render는 개발 시각 검수용 pypdfium2/Pillow가 추가로 필요하며
기본 추출 의존성에 포함하지 않았다.
