# 의존성 라이선스 목록

포털이 **실행될 때 들어가는** 외부 구성요소와 라이선스입니다(명세 제출물 "의존성 라이선스 목록"). 개발할 때만 쓰는 도구(테스트·빌드 도구, 프론트 `devDependencies`)는 실행 이미지에 들어가지 않아 뺐습니다.

- 기준: `dev` `45ef651` (2026-11-23)
- 다시 만들기: `infra/licenses/collect.sh` (Docker만 필요. 의존성을 바꾼 PR에서 다시 돌려 아래 3절 표를 고칩니다. NLP는 실행 이미지를 먼저 빌드해 둡니다: `docker compose build nlp`)
- 라이선스는 각 패키지가 스스로 밝힌 값입니다(백엔드는 Maven POM, 프론트는 `package.json`, NLP는 파이썬 패키지 메타데이터). 이 문서는 법률 검토가 아니며, 상용 배포나 외부 공개 전에는 운영 측 담당이 확인합니다.

## 1. 요약

| 라이선스 | backend | frontend | nlp |
| --- | ---: | ---: | ---: |
| Apache-2.0 | 85 | - | 7 |
| MIT | 3 | 69 | 16 |
| BSD-3-Clause | 1 | - | 18 |
| EDL-1.0 (BSD-3-Clause와 같은 문구) | 7 | - | - |
| 여러 라이선스 동시 적용 (AND, 표 참고) | - | - | 4 |
| EPL-2.0 또는 LGPL-2.1 (둘 중 선택) | 2 | - | - |
| EPL-2.0 또는 GPL-2.0+Classpath Exception (둘 중 선택) | 2 | - | - |
| 둘 중 선택 (OR, 표 참고) | 1 | - | 1 |
| BSD-2-Clause | 1 | - | 1 |
| LGPL-3.0 | - | - | 2 |
| EPL-2.0 또는 EDL-1.0 (둘 중 선택) | 1 | - | - |
| EPL-2.0 | 1 | - | - |
| ISC | - | - | 1 |
| PSF-2.0 | - | - | 1 |
| **합계** | **104** | **69** | **51** |

- 대부분 허용형(Apache-2.0, MIT, BSD)입니다. 소스 공개 의무가 있는 라이선스(GPL)만 적용되는 의존성은 없습니다.
- "둘 중 선택"은 이용자가 하나를 골라 따르면 됩니다. logback·Jakarta API는 EPL-2.0, `HdrHistogram`은 BSD-2-Clause(또는 CC0), `packaging`은 Apache-2.0(또는 BSD-2-Clause) 쪽으로 봅니다.
- "AND"는 한 패키지 안의 여러 파일에 서로 다른 라이선스가 함께 있다는 뜻입니다. 해당 패키지는 `numpy`, `regex`, `torch`, `tqdm` 4개이고, `tqdm`의 MPL-2.0을 빼면 모두 허용형입니다.

### 주의해서 볼 것

| 대상 | 라이선스 | 이 포털에서 쓰는 방식 | 지켜야 할 것 |
| --- | --- | --- | --- |
| `psycopg`, `psycopg-binary` (NLP의 DB 드라이버) | LGPL-3.0 | 고치지 않고 라이브러리로 불러 씀 | 배포물에 LGPL 고지를 남기고, 이용자가 이 라이브러리를 다른 버전으로 바꿀 수 있어야 함(지금처럼 패키지로 설치하면 됨). 라이브러리 소스를 고치면 그 부분을 공개해야 함. 고지는 이 문서(저장소에 함께 배포)로 하고, 라이선스 원문은 NLP 이미지 안에 패키지와 함께 설치됨(`/opt/venv/lib/python3.13/site-packages/psycopg-3.3.8.dist-info/licenses/LICENSE.txt`, `psycopg_binary-3.3.8.dist-info/licenses/LICENSE.txt`, 2026-11-24 이미지에서 확인). 그래서 별도 NOTICE 파일은 두지 않음 |
| `tqdm` (NLP) | MPL-2.0 및 MIT | 고치지 않고 씀 | 파일을 고치면 그 파일을 공개. 고치지 않으면 고지만 |
| Eclipse Temurin JRE (backend 실행 이미지) | GPL-2.0 + Classpath Exception | JVM으로 실행만 함 | Classpath Exception 덕분에 포털 코드에는 GPL이 적용되지 않음 |

## 2. 실행 이미지와 모델

수집 스크립트 대상이 아니라 손으로 적었습니다. 각 프로젝트 저장소의 LICENSE 파일로 확인합니다.

| 구성요소 | 쓰는 곳 | 라이선스 |
| --- | --- | --- |
| PostgreSQL 17 + pgvector (`pgvector/pgvector:pg17`) | `db` | PostgreSQL License (둘 다) |
| nginx (`nginx/nginx-unprivileged:1.30.7-alpine-slim`) | `frontend` | BSD-2-Clause |
| Eclipse Temurin 21 JRE (`eclipse-temurin:21-jre-noble`) | `backend` | GPL-2.0 + Classpath Exception |
| Python 3.13 (`python:3.13-slim-trixie`) | `nlp` | PSF-2.0 |
| cloudflared (`cloudflare/cloudflared:2026.10.7`) | 접속 프록시(`compose.proxy.yaml`) | Apache-2.0 |
| 임베딩 모델 `intfloat/multilingual-e5-small` (리비전 고정, 이미지에 포함) | `nlp` | MIT (모델 카드의 `license: mit`, 이미지 안 README에서 확인) |
| 베이스 이미지의 OS 패키지(Debian·Ubuntu·Alpine) | 모든 이미지 | 패키지마다 다름. 이미지 안 `/usr/share/doc/<패키지>/copyright`(Debian·Ubuntu)와 `apk info --license <패키지>`(Alpine)로 확인 |

## 3. 세부 목록

### 백엔드 (Gradle runtimeClasspath, 실행 jar에 들어가는 것)

| 이름 | 버전 | 라이선스(원문 표기) |
| --- | --- | --- |
| `ch.qos.logback:logback-classic` | 1.5.38 | EPL-2.0 / LGPL-2.1-only |
| `ch.qos.logback:logback-core` | 1.5.38 | EPL-2.0 / LGPL-2.1-only |
| `com.fasterxml.jackson.core:jackson-annotations` | 2.21 | The Apache Software License, Version 2.0 |
| `com.fasterxml:classmate` | 1.7.3 | Apache License, Version 2.0 |
| `com.sun.istack:istack-commons-runtime` | 4.1.2 | Eclipse Distribution License - v 1.0 |
| `com.zaxxer:HikariCP` | 7.0.2 | The Apache Software License, Version 2.0 |
| `commons-logging:commons-logging` | 1.3.6 | Apache-2.0 |
| `io.micrometer:micrometer-commons` | 1.17.2 | The Apache Software License, Version 2.0 |
| `io.micrometer:micrometer-core` | 1.17.2 | The Apache Software License, Version 2.0 |
| `io.micrometer:micrometer-jakarta9` | 1.17.2 | The Apache Software License, Version 2.0 |
| `io.micrometer:micrometer-observation` | 1.17.2 | The Apache Software License, Version 2.0 |
| `jakarta.activation:jakarta.activation-api` | 2.1.4 | EDL 1.0 |
| `jakarta.annotation:jakarta.annotation-api` | 3.0.0 | EPL 2.0 / GPL2 w/ CPE |
| `jakarta.inject:jakarta.inject-api` | 2.0.1 | The Apache Software License, Version 2.0 |
| `jakarta.persistence:jakarta.persistence-api` | 3.2.0 | Eclipse Public License v. 2.0 / Eclipse Distribution License v. 1.0 |
| `jakarta.transaction:jakarta.transaction-api` | 2.0.1 | EPL 2.0 / GPL2 w/ CPE |
| `jakarta.validation:jakarta.validation-api` | 3.1.1 | Apache License 2.0 |
| `jakarta.xml.bind:jakarta.xml.bind-api` | 4.0.5 | Eclipse Distribution License - v 1.0 |
| `net.bytebuddy:byte-buddy` | 1.18.15 | Apache License, Version 2.0 |
| `org.antlr:antlr4-runtime` | 4.13.2 | BSD-3-Clause |
| `org.apache.logging.log4j:log4j-api` | 2.25.5 | Apache-2.0 |
| `org.apache.logging.log4j:log4j-to-slf4j` | 2.25.5 | Apache-2.0 |
| `org.apache.tomcat.embed:tomcat-embed-core` | 11.0.27 | Apache License, Version 2.0 |
| `org.apache.tomcat.embed:tomcat-embed-el` | 11.0.27 | Apache License, Version 2.0 |
| `org.apache.tomcat.embed:tomcat-embed-websocket` | 11.0.27 | Apache License, Version 2.0 |
| `org.aspectj:aspectjweaver` | 1.9.25.1 | Eclipse Public License - v 2.0 |
| `org.checkerframework:checker-qual` | 3.55.1 | The MIT License |
| `org.eclipse.angus:angus-activation` | 2.0.3 | EDL 1.0 |
| `org.flywaydb:flyway-core` | 12.4.0 | Apache License, Version 2.0 |
| `org.flywaydb:flyway-database-postgresql` | 12.4.0 | Apache License, Version 2.0 |
| `org.glassfish.jaxb:jaxb-core` | 4.0.9 | Eclipse Distribution License - v 1.0 |
| `org.glassfish.jaxb:jaxb-runtime` | 4.0.9 | Eclipse Distribution License - v 1.0 |
| `org.glassfish.jaxb:txw2` | 4.0.9 | Eclipse Distribution License - v 1.0 |
| `org.hdrhistogram:HdrHistogram` | 2.2.2 | Public Domain, per Creative Commons CC0 / BSD-2-Clause |
| `org.hibernate.models:hibernate-models` | 1.1.2 | Apache License Version 2.0 |
| `org.hibernate.orm:hibernate-core` | 7.4.13.Final | Apache License, Version 2.0 |
| `org.hibernate.orm:hibernate-platform` | 7.4.13.Final | Apache License, Version 2.0 |
| `org.hibernate.validator:hibernate-validator` | 9.1.5.Final | Apache License 2.0 |
| `org.jboss.logging:jboss-logging` | 3.6.3.Final | Apache License 2.0 |
| `org.jspecify:jspecify` | 1.0.1 | The Apache License, Version 2.0 |
| `org.postgresql:postgresql` | 42.7.14 | BSD-2-Clause |
| `org.slf4j:jul-to-slf4j` | 2.0.20 | MIT |
| `org.slf4j:slf4j-api` | 2.0.20 | MIT |
| `org.springframework.boot:spring-boot` | 4.1.2 | Apache License, Version 2.0 |
| `org.springframework.boot:spring-boot-actuator` | 4.1.2 | Apache License, Version 2.0 |
| `org.springframework.boot:spring-boot-actuator-autoconfigure` | 4.1.2 | Apache License, Version 2.0 |
| `org.springframework.boot:spring-boot-autoconfigure` | 4.1.2 | Apache License, Version 2.0 |
| `org.springframework.boot:spring-boot-data-commons` | 4.1.2 | Apache License, Version 2.0 |
| `org.springframework.boot:spring-boot-data-jpa` | 4.1.2 | Apache License, Version 2.0 |
| `org.springframework.boot:spring-boot-flyway` | 4.1.2 | Apache License, Version 2.0 |
| `org.springframework.boot:spring-boot-health` | 4.1.2 | Apache License, Version 2.0 |
| `org.springframework.boot:spring-boot-hibernate` | 4.1.2 | Apache License, Version 2.0 |
| `org.springframework.boot:spring-boot-http-client` | 4.1.2 | Apache License, Version 2.0 |
| `org.springframework.boot:spring-boot-http-converter` | 4.1.2 | Apache License, Version 2.0 |
| `org.springframework.boot:spring-boot-jackson` | 4.1.2 | Apache License, Version 2.0 |
| `org.springframework.boot:spring-boot-jdbc` | 4.1.2 | Apache License, Version 2.0 |
| `org.springframework.boot:spring-boot-jpa` | 4.1.2 | Apache License, Version 2.0 |
| `org.springframework.boot:spring-boot-micrometer-metrics` | 4.1.2 | Apache License, Version 2.0 |
| `org.springframework.boot:spring-boot-micrometer-observation` | 4.1.2 | Apache License, Version 2.0 |
| `org.springframework.boot:spring-boot-persistence` | 4.1.2 | Apache License, Version 2.0 |
| `org.springframework.boot:spring-boot-restclient` | 4.1.2 | Apache License, Version 2.0 |
| `org.springframework.boot:spring-boot-security` | 4.1.2 | Apache License, Version 2.0 |
| `org.springframework.boot:spring-boot-servlet` | 4.1.2 | Apache License, Version 2.0 |
| `org.springframework.boot:spring-boot-sql` | 4.1.2 | Apache License, Version 2.0 |
| `org.springframework.boot:spring-boot-starter` | 4.1.2 | Apache License, Version 2.0 |
| `org.springframework.boot:spring-boot-starter-actuator` | 4.1.2 | Apache License, Version 2.0 |
| `org.springframework.boot:spring-boot-starter-data-jpa` | 4.1.2 | Apache License, Version 2.0 |
| `org.springframework.boot:spring-boot-starter-flyway` | 4.1.2 | Apache License, Version 2.0 |
| `org.springframework.boot:spring-boot-starter-jackson` | 4.1.2 | Apache License, Version 2.0 |
| `org.springframework.boot:spring-boot-starter-jdbc` | 4.1.2 | Apache License, Version 2.0 |
| `org.springframework.boot:spring-boot-starter-logging` | 4.1.2 | Apache License, Version 2.0 |
| `org.springframework.boot:spring-boot-starter-micrometer-metrics` | 4.1.2 | Apache License, Version 2.0 |
| `org.springframework.boot:spring-boot-starter-restclient` | 4.1.2 | Apache License, Version 2.0 |
| `org.springframework.boot:spring-boot-starter-security` | 4.1.2 | Apache License, Version 2.0 |
| `org.springframework.boot:spring-boot-starter-tomcat` | 4.1.2 | Apache License, Version 2.0 |
| `org.springframework.boot:spring-boot-starter-tomcat-runtime` | 4.1.2 | Apache License, Version 2.0 |
| `org.springframework.boot:spring-boot-starter-validation` | 4.1.2 | Apache License, Version 2.0 |
| `org.springframework.boot:spring-boot-starter-webmvc` | 4.1.2 | Apache License, Version 2.0 |
| `org.springframework.boot:spring-boot-tomcat` | 4.1.2 | Apache License, Version 2.0 |
| `org.springframework.boot:spring-boot-transaction` | 4.1.2 | Apache License, Version 2.0 |
| `org.springframework.boot:spring-boot-validation` | 4.1.2 | Apache License, Version 2.0 |
| `org.springframework.boot:spring-boot-web-server` | 4.1.2 | Apache License, Version 2.0 |
| `org.springframework.boot:spring-boot-webmvc` | 4.1.2 | Apache License, Version 2.0 |
| `org.springframework.data:spring-data-commons` | 4.1.2 | Apache License, Version 2.0 |
| `org.springframework.data:spring-data-jpa` | 4.1.2 | Apache License, Version 2.0 |
| `org.springframework.security:spring-security-config` | 7.1.2 | Apache License, Version 2.0 |
| `org.springframework.security:spring-security-core` | 7.1.2 | Apache License, Version 2.0 |
| `org.springframework.security:spring-security-crypto` | 7.1.2 | Apache License, Version 2.0 |
| `org.springframework.security:spring-security-web` | 7.1.2 | Apache License, Version 2.0 |
| `org.springframework:spring-aop` | 7.0.10 | Apache License, Version 2.0 |
| `org.springframework:spring-aspects` | 7.0.10 | Apache License, Version 2.0 |
| `org.springframework:spring-beans` | 7.0.10 | Apache License, Version 2.0 |
| `org.springframework:spring-context` | 7.0.10 | Apache License, Version 2.0 |
| `org.springframework:spring-core` | 7.0.10 | Apache License, Version 2.0 |
| `org.springframework:spring-expression` | 7.0.10 | Apache License, Version 2.0 |
| `org.springframework:spring-jdbc` | 7.0.10 | Apache License, Version 2.0 |
| `org.springframework:spring-orm` | 7.0.10 | Apache License, Version 2.0 |
| `org.springframework:spring-tx` | 7.0.10 | Apache License, Version 2.0 |
| `org.springframework:spring-web` | 7.0.10 | Apache License, Version 2.0 |
| `org.springframework:spring-webmvc` | 7.0.10 | Apache License, Version 2.0 |
| `org.yaml:snakeyaml` | 2.6 | Apache License, Version 2.0 |
| `tools.jackson.core:jackson-core` | 3.1.7 | The Apache Software License, Version 2.0 |
| `tools.jackson.core:jackson-databind` | 3.1.7 | The Apache Software License, Version 2.0 |
| `tools.jackson:jackson-bom` | 3.1.7 | Apache License, Version 2.0 |

### 프론트 (npm 실행 의존성, 화면 번들)

| 이름 | 버전 | 라이선스(원문 표기) |
| --- | --- | --- |
| `@ant-design/colors` | 8.0.1 | MIT |
| `@ant-design/cssinjs` | 2.1.2 | MIT |
| `@ant-design/cssinjs-utils` | 2.1.2 | MIT |
| `@ant-design/fast-color` | 3.0.1 | MIT |
| `@ant-design/icons` | 6.3.4 | MIT |
| `@ant-design/icons-svg` | 4.6.0 | MIT |
| `@ant-design/react-slick` | 2.0.0 | MIT |
| `@babel/runtime` | 7.29.10 | MIT |
| `@babel/runtime` | 8.0.8 | MIT |
| `@emotion/hash` | 0.8.0 | MIT |
| `@emotion/unitless` | 0.7.5 | MIT |
| `@rc-component/async-validator` | 6.0.0 | MIT |
| `@rc-component/cascader` | 1.22.0 | MIT |
| `@rc-component/checkbox` | 2.0.0 | MIT |
| `@rc-component/collapse` | 1.2.0 | MIT |
| `@rc-component/color-picker` | 3.1.1 | MIT |
| `@rc-component/context` | 2.0.2 | MIT |
| `@rc-component/dialog` | 1.10.0 | MIT |
| `@rc-component/drawer` | 1.4.2 | MIT |
| `@rc-component/dropdown` | 1.0.3 | MIT |
| `@rc-component/form` | 1.8.6 | MIT |
| `@rc-component/image` | 1.10.0 | MIT |
| `@rc-component/input` | 1.3.1 | MIT |
| `@rc-component/input-number` | 1.6.2 | MIT |
| `@rc-component/listy` | 1.2.3 | MIT |
| `@rc-component/mentions` | 1.12.0 | MIT |
| `@rc-component/menu` | 1.5.0 | MIT |
| `@rc-component/mini-decimal` | 1.1.4 | MIT |
| `@rc-component/motion` | 1.3.3 | MIT |
| `@rc-component/mutate-observer` | 2.0.1 | MIT |
| `@rc-component/notification` | 2.1.1 | MIT |
| `@rc-component/overflow` | 1.0.1 | MIT |
| `@rc-component/pagination` | 1.4.0 | MIT |
| `@rc-component/picker` | 1.12.2 | MIT |
| `@rc-component/portal` | 2.2.1 | MIT |
| `@rc-component/progress` | 1.0.3 | MIT |
| `@rc-component/qrcode` | 2.0.0 | MIT |
| `@rc-component/rate` | 1.0.1 | MIT |
| `@rc-component/resize-observer` | 1.1.2 | MIT |
| `@rc-component/segmented` | 1.4.0 | MIT |
| `@rc-component/select` | 1.10.1 | MIT |
| `@rc-component/slider` | 1.1.1 | MIT |
| `@rc-component/steps` | 1.2.3 | MIT |
| `@rc-component/switch` | 1.0.3 | MIT |
| `@rc-component/table` | 1.11.1 | MIT |
| `@rc-component/tabs` | 1.13.0 | MIT |
| `@rc-component/tooltip` | 1.5.2 | MIT |
| `@rc-component/tour` | 2.4.0 | MIT |
| `@rc-component/tree` | 1.4.0 | MIT |
| `@rc-component/tree-select` | 1.16.1 | MIT |
| `@rc-component/trigger` | 3.10.1 | MIT |
| `@rc-component/upload` | 1.1.1 | MIT |
| `@rc-component/util` | 1.14.0 | MIT |
| `@rc-component/virtual-list` | 1.6.0 | MIT |
| `antd` | 6.6.8 | MIT |
| `clsx` | 2.1.1 | MIT |
| `compute-scroll-into-view` | 3.1.1 | MIT |
| `csstype` | 3.2.3 | MIT |
| `dayjs` | 1.11.23 | MIT |
| `is-mobile` | 5.0.0 | MIT |
| `json2mq` | 0.2.0 | MIT |
| `react` | 19.3.1 | MIT |
| `react-dom` | 19.3.1 | MIT |
| `react-is` | 19.3.1 | MIT |
| `scheduler` | 0.28.0 | MIT |
| `scroll-into-view-if-needed` | 3.1.0 | MIT |
| `string-convert` | 0.2.1 | MIT |
| `stylis` | 4.4.0 | MIT |
| `throttle-debounce` | 5.0.2 | MIT |

### NLP (실행 이미지에 설치된 패키지)

| 이름 | 버전 | 라이선스(원문 표기) |
| --- | --- | --- |
| `annotated-doc` | 0.0.6 | MIT |
| `annotated-types` | 0.8.0 | MIT |
| `anyio` | 4.16.0 | MIT |
| `click` | 8.5.1 | BSD-3-Clause |
| `cloudpickle` | 3.1.2 | BSD License |
| `fastapi` | 0.162.2 | MIT |
| `filelock` | 4.2.4 | MIT |
| `fsspec` | 2026.9.0 | BSD-3-Clause |
| `h11` | 0.16.0 | MIT License |
| `hf-xet` | 1.8.0 | Apache-2.0 |
| `httpcore2` | 2.16.0 | BSD-3-Clause |
| `httpx2` | 2.16.0 | BSD-3-Clause |
| `huggingface_hub` | 2.4.0 | Apache Software License |
| `idna` | 3.20 | BSD-3-Clause |
| `Jinja2` | 3.1.6 | BSD License |
| `joblib` | 1.6.0 | BSD-3-Clause |
| `markdown-it-py` | 4.3.0 | MIT License |
| `MarkupSafe` | 3.0.3 | BSD-3-Clause |
| `mdurl` | 0.1.2 | MIT License |
| `mpmath` | 1.3.0 | BSD License |
| `narwhals` | 2.28.0 | MIT |
| `networkx` | 3.7 | BSD-3-Clause |
| `numpy` | 2.5.5 | BSD-3-Clause AND 0BSD AND MIT AND Zlib AND CC0-1.0 |
| `opentelemetry-api` | 1.45.2 | Apache-2.0 |
| `packaging` | 26.3 | Apache-2.0 OR BSD-2-Clause |
| `psycopg` | 3.3.8 | LGPL-3.0-only |
| `psycopg-binary` | 3.3.8 | LGPL-3.0-only |
| `pydantic` | 2.14.3 | MIT |
| `pydantic_core` | 2.50.4 | MIT |
| `Pygments` | 2.21.0 | BSD-2-Clause |
| `pypdf` | 6.21.4 | BSD-3-Clause |
| `PyYAML` | 6.0.3 | MIT License |
| `regex` | 2026.11.15 | Apache-2.0 AND CNRI-Python |
| `rich` | 15.0.0 | MIT License |
| `safetensors` | 0.8.0 | Apache Software License |
| `scikit-learn` | 1.9.1 | BSD-3-Clause |
| `scipy` | 1.18.1 | BSD License |
| `sentence-transformers` | 6.2.0 | Apache-2.0 |
| `shellingham` | 1.5.4 | ISC License (ISCL) |
| `starlette` | 1.10.0 | BSD-3-Clause |
| `sympy` | 1.14.0 | BSD License |
| `threadpoolctl` | 3.8.0 | BSD-3-Clause |
| `tokenizers` | 0.23.3 | Apache Software License |
| `torch` | 2.14.1+cpu | Apache-2.0 AND Apache-2.0 WITH LLVM-exception AND BSD-2-Clause AND BSD-3-Clause AND BSL-1.0 AND MIT |
| `tqdm` | 4.70.1 | MPL-2.0 AND MIT |
| `transformers` | 5.23.0 | Apache 2.0 License |
| `truststore` | 0.10.5 | MIT |
| `typer` | 0.29.1 | MIT |
| `typing-inspection` | 0.4.5 | MIT |
| `typing_extensions` | 4.16.0 | PSF-2.0 |
| `uvicorn` | 0.54.0 | BSD-3-Clause |
