#!/usr/bin/env bash
# 깨끗한 사본에서 릴리스 빌드: 커밋 H 를 $WORK/release 에 받아 history 파일을 만들고, 코어 · 경제 테스트와 jar.
#   bash tools/release.sh <작업 폴더> [커밋, 기본 HEAD]      (결과: <작업 폴더>/release/{plugin,economy}/build/libs)
# 테스트 결과는 이 출력이 아니라 build/test-results/test/*.xml 에서 직접 셀 것.
set -e
WORK=${1:?작업 폴더}; REPO=$(cd "$(dirname "$0")/.." && pwd); H=${2:-$(git -C "$REPO" rev-parse HEAD)}
[ -d "$WORK/release/.git" ] || git clone -q "$REPO" "$WORK/release"
cd "$WORK/release" && git fetch -q "$REPO" "$H" && git checkout -q -- . && git clean -qfd -e build && git checkout -q --detach "$H"
python3 tools/content_history.py | tail -1; python3 tools/messages_history.py plugin | tail -1
python3 tools/content_history.py economy/content economy/src/main/resources/default-content-history.txt | tail -1; python3 tools/messages_history.py economy | tail -1
export JAVA_HOME=${JAVA_HOME:-/opt/jdk25/jdk-25.0.5+8} PATH=$JAVA_HOME/bin:$PATH
summ(){ python3 - <<'P'
import glob,xml.etree.ElementTree as ET
t=f=0
for x in glob.glob('build/test-results/test/*.xml'):
    r=ET.parse(x).getroot(); t+=int(r.get('tests'));f+=int(r.get('failures'))+int(r.get('errors'))
    for c in r.findall('testcase'):
        for k in list(c.findall('failure'))+list(c.findall('error')): print(r.get('name'),c.get('name'),(k.get('message') or '')[:300])
print('tests',t,'bad',f)
P
}
set +e
G="-Porg.gradle.java.installations.paths=$JAVA_HOME"
cd "$WORK/release/plugin" && ./gradlew cleanTest test -q $G >/dev/null 2>&1; echo core; summ; rm -rf build/libs && ./gradlew jar -q $G >/dev/null 2>&1; ls build/libs
cd "$WORK/release/economy" && ./gradlew cleanTest test -q $G >/dev/null 2>&1; echo eco; summ; rm -rf build/libs && ./gradlew jar -q $G >/dev/null 2>&1; ls build/libs
