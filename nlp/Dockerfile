# NLP 문서 색인 API. 의존성 설치, 모델 받기, 실행을 단계로 나눈다
# 실행 이미지에는 가상환경, 고정 모델, 앱 코드만 남긴다

# 1단계: 파이썬 의존성. requirements 파일이 그대로면 캐시를 다시 쓴다
FROM python:3.13-slim-trixie AS deps
ENV PIP_NO_CACHE_DIR=1 PIP_DISABLE_PIP_VERSION_CHECK=1
RUN python -m venv /opt/venv
ENV PATH=/opt/venv/bin:$PATH
# torch는 CPU 전용 색인에서 받는다. PyPI 기본 휠은 amd64에서 CUDA 묶음(수 GB)을 함께 받는다
# 운영 장비(Apple Silicon, Colima)에는 GPU가 없어 CPU 휠로 충분하다
RUN pip install --index-url https://download.pytorch.org/whl/cpu torch==2.14.1
COPY requirements-index-api.txt requirements-documents.txt requirements-embedding.txt ./
RUN pip install -r requirements-index-api.txt
# 설치 도구는 실행에 쓰지 않는다. 남겨 두면 그 안에 묶인 옛 라이브러리(urllib3, msgpack 등)가 취약점 검사에 걸린다
RUN pip uninstall -y setuptools && python -m pip uninstall -y pip

# 2단계: 고정 E5 모델. 앱 코드가 바뀌어도 다시 받지 않도록 코드보다 먼저, 따로 받는다
# 값은 ask_lab/embedding.py의 MODEL_ID, REVISION과 같아야 한다. 다르면 runtime 단계 검사에서 빌드가 실패한다
FROM deps AS model
ARG MODEL_ID=intfloat/multilingual-e5-small
ARG MODEL_REVISION=614241f622f53c4eeff9890bdc4f31cfecc418b3
ENV HF_HUB_DISABLE_TELEMETRY=1
# 받을 파일 목록도 embedding.fetch_model과 같게 둔다(onnx 등 쓰지 않는 형식은 받지 않는다)
RUN python -c "from huggingface_hub import snapshot_download; snapshot_download('${MODEL_ID}', revision='${MODEL_REVISION}', cache_dir='/models', token=False, allow_patterns=['*.json', '1_Pooling/config.json', 'model.safetensors', 'sentencepiece.bpe.model', 'README.md'], ignore_patterns=['onnx/*', 'openvino/*', '.eval_results/*'])"

# 3단계: 실행. CI가 이 단계만 캐시 없이 다시 빌드해 OS 보안 수정판을 반영한다(#60)
FROM python:3.13-slim-trixie AS runtime
RUN apt-get update && apt-get upgrade -y --no-install-recommends && rm -rf /var/lib/apt/lists/*
# 베이스 이미지의 시스템 pip도 실행에 쓰지 않아 지운다(위와 같은 이유)
RUN python -m pip uninstall -y pip
# backend와 같은 UID다. 업로드 폴더를 읽기 전용으로 함께 쓴다
RUN groupadd --gid 10001 app && useradd --uid 10001 --gid app --shell /usr/sbin/nologin app
COPY --from=deps /opt/venv /opt/venv
COPY --from=model /models /models
WORKDIR /app
COPY ask_lab ./ask_lab
# HF_*_OFFLINE: 실행 중에는 모델을 내려받지 않는다. 운영 장비에서 외부로 나가는 요청을 막는다
ENV PATH=/opt/venv/bin:$PATH \
    PYTHONUNBUFFERED=1 \
    PYTHONDONTWRITEBYTECODE=1 \
    NLP_MODEL_CACHE=/models \
    NLP_UPLOAD_ROOT=/data/uploads \
    HF_HUB_OFFLINE=1 \
    TRANSFORMERS_OFFLINE=1 \
    HF_HUB_DISABLE_TELEMETRY=1
# 2단계의 모델 값이 코드와 어긋나면 첫 색인 때가 아니라 지금 실패시킨다
RUN python -c "from ask_lab.embedding import model_path; import sys; sys.exit(0 if model_path('/models').is_dir() else 'model snapshot mismatch: check MODEL_ID/MODEL_REVISION')"
USER app
EXPOSE 8000
# 작업 상태를 프로세스 메모리에 두므로 워커는 하나다(nlp/INTEGRATION.md)
CMD ["uvicorn", "ask_lab.index_api:app_from_env", "--factory", "--host", "0.0.0.0", "--port", "8000", "--workers", "1"]
