"""백엔드 런타임 의존성의 라이선스를 Gradle 캐시의 POM에서 읽는다(표준 라이브러리만).

입력: `gradlew dependencies --configuration runtimeClasspath` 출력(표준 입력)
출력: 이름<TAB>버전<TAB>라이선스 줄(표준 출력)

POM에 라이선스가 없으면 parent POM을 따라 올라간다. Gradle이 의존성을 받을 때 parent POM도
캐시에 받아 두므로 네트워크를 쓰지 않는다. 끝까지 못 찾으면 "확인 필요"로 남긴다.
"""
import glob
import os
import re
import sys
import xml.etree.ElementTree as ET

CACHE = os.environ.get("GRADLE_CACHE", "/root/.gradle/caches/modules-2/files-2.1")
# "+--- group:artifact:1.0 -> 1.2 (*)" 에서 실제로 쓰는 버전(화살표 뒤)을 고른다
LINE = re.compile(r"[+\\]--- ([^:\s]+):([^:\s]+):?([^\s]*)(?: -> ([^\s]+))?")


def pom_path(group, artifact, version):
    found = glob.glob(os.path.join(CACHE, group, artifact, version, "*", f"{artifact}-{version}.pom"))
    return found[0] if found else None


def local(tag):
    return tag.rsplit("}", 1)[-1]


def child(node, name):
    return next((c for c in node if local(c.tag) == name), None) if node is not None else None


def licenses(group, artifact, version, depth=0):
    path = pom_path(group, artifact, version)
    if path is None or depth > 6:
        return []
    root = ET.parse(path).getroot()
    declared = child(root, "licenses")
    names = [(child(lic, "name").text or "").strip()
             for lic in (declared if declared is not None else [])
             if child(lic, "name") is not None]
    if names:
        return names
    parent = child(root, "parent")
    if parent is None:
        return []
    return licenses(child(parent, "groupId").text, child(parent, "artifactId").text,
                    child(parent, "version").text, depth + 1)


def main():
    seen = {}
    for line in sys.stdin:
        match = LINE.search(line)
        if not match:
            continue
        group, artifact, declared, resolved = match.groups()
        version = resolved or declared
        if version and not version.startswith("("):
            seen[f"{group}:{artifact}"] = version
    for name in sorted(seen):
        group, artifact = name.split(":")
        found = licenses(group, artifact, seen[name])
        print(f"{name}\t{seen[name]}\t{' / '.join(found) if found else '확인 필요'}")


if __name__ == "__main__":
    main()
