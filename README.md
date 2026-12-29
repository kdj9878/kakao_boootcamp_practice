# 부트캠프 실습 모음

언어·기술별로 실습을 분류하고, 각 실습 디렉터리에서 독립적으로 실행한다.

## 디렉터리 구조

```text
.
├── README.md                        # 전체 실습 목록과 추가 규칙
├── .gitignore                       # 공통 생성 파일 제외 규칙
└── java/
    └── jvm-memory/
        ├── README.md                # 실행·관찰 가이드
        ├── VISUALVM.md              # Heap 그래프·힙덤프로 관찰
        ├── run.sh                   # GC 선택 및 실습 실행
        ├── verify.sh                # 네 GC 실행 검증
        ├── src/
        │   ├── JvmMemoryLab.java
        │   └── StageDiagnostics.java
        ├── out/                     # 컴파일 결과 (Git 제외)
        └── observations/            # 관찰 기록 (Git 제외)
```

## 실습 목록

| 분류 | 실습 | 주요 내용 | 실행 환경 |
| --- | --- | --- | --- |
| Java | [JVM 메모리 관찰](java/jvm-memory/README.md) | Heap 할당·참조 제거·GC, Serial·Parallel·G1·ZGC 비교 | JDK 21 HotSpot |

JVM 메모리 실습은 프로젝트 루트에서 `cd java/jvm-memory`로 이동한 뒤 해당 가이드를 따른다.
프로젝트 루트에서 `bash java/jvm-memory/run.sh serial`로 바로 실행할 수도 있다.

## 실습 추가 규칙

- 기본 경로는 `<언어 또는 기술>/<실습 주제>/`로 한다. 예: `java/collections/`, `python/asyncio/`, `database/transactions/`.
- 디렉터리 이름은 소문자 영문과 하이픈을 사용한다.
- 각 실습에 `README.md`를 두고 목적, 필요한 환경, 실행 방법, 관찰할 내용을 기록한다.
- 소스 코드는 `src/`에 둔다. 빌드 도구나 프레임워크가 필요한 실습은 해당 도구의 표준 구조를 따른다.
- 빌드 결과와 실행 기록은 해당 실습 안에 둔다. 공통 `.gitignore`는 모든 깊이의 `out/`, `observations/`, `gc.log*`를 제외한다.
- 새 실습을 추가하면 위 실습 목록에 가이드 링크를 등록한다.
