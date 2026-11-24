"""NLP 실행 이미지에 설치된 파이썬 패키지의 라이선스를 메타데이터에서 읽는다(표준 라이브러리만).

출력: 이름<TAB>버전<TAB>라이선스 줄. License-Expression(SPDX) → 분류자(Classifier) → License 순으로 본다.
"""
import importlib.metadata as metadata


def license_of(meta):
    expression = meta.get("License-Expression")
    if expression:
        return expression
    classifiers = [c.split("::")[-1].strip() for c in (meta.get_all("Classifier") or [])
                   if c.startswith("License ::")]
    if classifiers:
        return " / ".join(classifiers)
    text = (meta.get("License") or "").strip().splitlines()
    return text[0][:60] if text else "확인 필요"


for dist in sorted(metadata.distributions(), key=lambda d: d.metadata["Name"].lower()):
    print(f"{dist.metadata['Name']}\t{dist.version}\t{license_of(dist.metadata)}")
