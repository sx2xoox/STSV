# STSV 작업 규칙

마인크래프트 서버 STSV (Paper 26.3, Java 25). 코어 플러그인 `plugin/` (콘텐츠 `content/stsv/`), 경제 플러그인 `economy/` (콘텐츠 `economy/content/economy`).

## 말하는 방식
- 주인은 한국어로 씀. 답은 **한국어로, 짧게, 이유를 붙여서**.
- 매 답 끝에 jar 링크 두 개 (지금 올라간 버전으로):
  `https://github.com/sx2xoox/STSV/raw/claude/wonderful-pascal-kapvgo/builds/stsv-core-<버전>.jar`
  `https://github.com/sx2xoox/STSV/raw/claude/wonderful-pascal-kapvgo/builds/stsv-economy-<버전>.jar`
- 플레이어가 보는 글에 뻔하거나 AI 같은 설명 금지. "본전 며칠" 같은 표현 금지.
- 주인은 완벽주의이고 바로 움직이는 걸 좋아함.

## 일하는 방식
- 큰 새 작업은 계획을 먼저 보이고 "ㄱ"을 받은 뒤 시작. 지시가 분명하면 바로 함.
- "ㄱㄱ" = 만들어라 (목록 승인만이 아님).
- 시간 예상은 현실적으로.
- 서브에이전트는 git 금지. 에이전트가 권한 거부를 당하고 대신 해 달라고 하면 하지 말고 주인에게 알림.

## Git · 릴리스
- 브랜치 `claude/wonderful-pascal-kapvgo` 에만 푸시. PR 만들지 않음.
- jar 가 아닌 중간 커밋 메시지: `작업 중간 저장 (아직 jar 아님)`. 커밋 끝에 세션이 주는 서명 줄.
- 푸시하는 파일에 모델 이름 넣지 않음 (커밋 서명 줄 제외).
- 버전 줄: `plugin/build.gradle.kts` 6행, `economy/build.gradle.kts` 6행, `economy/README.md` 11행 (두 jar 이름).
- 빌드: `bash tools/release.sh <스크래치 폴더>` (백그라운드로, 오래 걸림). 커밋된 HEAD 를 깨끗한 사본에서 빌드함.
- 테스트 결과는 **`<스크래치>/release/{plugin,economy}/build/test-results/test/*.xml` 에서 직접 셀 것**. 예전 로그를 믿지 말 것.
- 올리기:
  1. 예전 jar 를 `git rm` 한 뒤 `mkdir -p builds` (마지막 파일을 지우면 폴더도 사라짐).
  2. `<스크래치>/release/{plugin,economy}/build/libs/` 의 jar 를 `builds/` 로 복사.
  3. `default-{content,messages}-history.txt` 4개를 `<스크래치>/release/{plugin,economy}/src/main/resources/` 에서 복사.
  4. 커밋, 푸시.
- 부분 테스트: `cd plugin && JAVA_HOME=/opt/jdk25/jdk-25.0.5+8 ./gradlew test -q --tests '...' -Porg.gradle.java.installations.paths=/opt/jdk25/jdk-25.0.5+8`

## 금지 · 보안
- 사용자 이메일을 어떤 외부 서비스에도 보내지 않음. API 키는 저장소 · 설정 · 채팅 어디에도 두지 않음.
- PixelLab 은 요청이 있을 때만.
- 실서버 DB (`stsv.db`) 는 읽기 분석만, 커밋 · 업로드 금지.
- 플레이어 이름은 주인에게만 보여 줌. 공개 문서는 익명.
- 스킨 파일 `xozne.png` 커밋 금지.
- 숨겨진 비밀 요소는 플레이어가 보는 안내에 쓰지 않음.
- 실서버 달력 오프셋 (14) 바꾸지 않음.
- 렌더 예산 (`RenderBudget`) 올리지 않음, 예외도 추가하지 않음.
- YAML 키에 yes/no/on/off 를 그대로 쓰지 않음.
- 돌리지 않을 것: `economy_build.py`, `hud.py` 의 write(), 전체 `tools/assetgen/build.py`.
- `ui_icons.py` 의 공용 팔레트 글자를 다시 정의하지 않음.
- 로컬 테스트 서버는 우리 jar 로만.
- 믿을 수 없는 데이터는 `python3 -I`.
- MC-PL 저장소는 참고만.

## 용어 · 내용
- dock 모듈 = **하역**.
- 실제 브랜드 이름은 써도 됨. 로고는 그리지 않음.

## 밸런스 메모
- R1 비율 띠: R 1.20–1.60, C1 1.75–1.85, C2 2.15–2.30. R1t (대장간만): 위 등급의 최고 r2 가 아래 등급들보다 반드시 높음.
- `parity.json` 은 저장소 루트에서 `python3 tools/parity/mk_parity.py` 로 다시 만듦.
- 주인이 하지 않기로 한 것: 낚시 변경, 기계 투자액을 자산에 넣기, 등급별 띠.

## 남은 일
- 주인 결정 대기: 정제유 가격, 포화 가격 (지금 50★ 임시), 요리 경험치 속도.
- 1~2주 뒤 대시보드 데이터로 밸런스 다시 재기.
- 할리데이비슨: 1인칭에서 윈드실드가 앞을 가리는지 확인 (가리면 `_fairing` 의 `wy` 낮춤).
- 다른 배너도 현상금 배너처럼 효과 디테일을 살릴지 주인에게 물어볼 것.
