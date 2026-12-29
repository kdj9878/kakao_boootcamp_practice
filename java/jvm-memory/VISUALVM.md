# VisualVM으로 JVM 메모리 관찰하기

터미널에서는 Enter로 단계를 진행하고, VisualVM에서는 Heap 그래프와 힙덤프를 관찰한다.
단계별 텍스트 진단과 힙덤프는 자동 저장된다. PID나 저장 경로를 직접 설정할 필요가 없다. 먼저 **Serial**로 익힌 뒤 Parallel, G1, ZGC로 반복한다.

## 1. 설치와 실행

macOS + Homebrew 기준:

```bash
brew install --cask visualvm
open -a VisualVM
```

다른 OS나 수동 설치는 [공식 다운로드](https://visualvm.github.io/download)를 사용한다.
VisualVM을 실행하는 JDK와 관찰 대상 JDK를 구분한다. 이번 실습 대상은 JDK 21 HotSpot이다.

프로젝트 루트의 터미널에서 실습을 시작한다.

```bash
bash java/jvm-memory/run.sh serial
```

H0에서 Enter를 누르지 않고 대기한다. VisualVM 왼쪽 **Applications → Local**에서
`JvmMemoryLab`을 찾아 연다. 같은 이름이 여러 개면 터미널에 출력된 PID로 구분한다.
`Overview`에서 JVM과 `-XX:+UseSerialGC` 옵션을 확인하고, `Monitor` 탭을 연다.
같은 사용자 계정의 로컬 프로세스로 연결하므로 원격 JMX 포트를 열 필요는 없다.

## 2. 화면을 배치하는 방법

VisualVM을 크게 띄우고 터미널은 단계 이름이 보일 정도로 나란히 둔다.
한 단계마다 **5~10초 정도 대기**하여 그래프 샘플이 쌓인 다음 Enter를 누른다.
짧게 지나가면 그래프의 시간축에서 단계 구분이 어려워진다.

| 보고 싶은 내용 | VisualVM 화면 | 해석 |
| --- | --- | --- |
| 객체가 차지한 힙 | Monitor → Heap | Used와 Size를 구분. Size는 확보한 힙이며 최대 힙과 다를 수 있음 |
| 클래스 메타데이터 | Monitor → Metaspace | 이 실습에서는 큰 변화보다 연결·진단 도구의 클래스 로딩 영향도 보일 수 있음 |
| CodeHeap 등 개별 풀 | 선택 사항: MBeans 플러그인의 MemoryPool | 풀별 Usage의 used/committed/max |

메뉴 이름과 위치는 VisualVM 버전에 따라 조금 다를 수 있다.
기본 기능은 [공식 기능 안내](https://visualvm.github.io/features.html)를 참고한다.

## 3. Heap: 그래프가 올라갔다 내려오는 과정

| 단계 | VisualVM에서 할 일 | 확인할 내용 |
| --- | --- | --- |
| H0 | Monitor → Heap에서 초기 그래프 관찰 | 시작 기준값 |
| H1 | Enter 후 5~10초 대기 | 배열 32 MiB를 보관하여 Used 증가. GC가 발생해도 배열은 유지 |
| H2 | Enter 후 관찰만 수행 | 참조 제거 후에도 즉시 수거되지 않을 수 있음. 자연 GC로 줄어들 수도 있음 |
| H3 | Enter 후 GC 관련 변화 관찰 | 코드의 System.gc() 요청 후 Used가 내려가는지 확인 |

**H2에서는 Perform GC, Heap Dump, Memory Sampler/Profiler를 누르지 않는다.**
GC를 유발하거나 측정 상태를 바꿀 수 있다. 수거는 H3의 코드 요청으로 먼저 관찰한다.
별도 GC 요청이 필요할 때만 H3에서 `Perform GC`를 사용하고, 버튼을 누른 시점을 기록한다.
ZGC에서는 전체 수거 완료와 짧은 정지 구간을 구분하고, GC 로그로 완료를 확인한다.

배열과 참조 경로는 자동 생성된 **H1.hprof**를 **File → Load**로 열어 확인한다.
터미널에 출력된 해당 단계의 파일 경로를 사용한다. 덤프에서 `byte[]` / `[B`를 찾아
약 256 KiB짜리 배열들을 확인하고, 참조 경로를 따라 ArrayList와 `JvmMemoryLab.retained` 연결을 살펴본다.
힙에는 다른 byte 배열도 있으므로 전체 배열 개수를 128개로 해석하지 않는다.

자동 덤프는 `live=false`로 도달 불가능한 객체도 포함하며, 사전 Full GC를 요청하지 않는다.
H2 덤프에 배열이 있어도 참조가 유지된다고 단정하지 않는다. VisualVM은 도달 불가능한 객체를
별도 처리하거나 보기에서 제외할 수 있으므로 분석 도구의 표시 기준도 확인한다.
덤프의 일시 정지·할당·디스크 비용은 있으므로 GC 로그와 함께 해석한다.

## 4. GC별 비교와 확장

다음 실행에서는 `serial` 대신 `parallel`, `g1`, `zgc`를 지정한다.
매번 새 PID의 애플리케이션을 열고 동일한 단계에서 관찰한다.
128 MiB 힙과 Enter 대기는 학습 조건이며 성능 순위를 정하는 벤치마크가 아니다.

기본 Monitor와 저장된 힙덤프만으로 우선 실습한다. 필요할 때 **Tools → Plugins → Available Plugins**에서
다음 기능을 추가한다. [공식 플러그인 안내](https://visualvm.github.io/plugins.html)

- **MBeans Browser**: `java.lang → MemoryPool → 풀 이름 → Usage`에서 개별 메모리 풀 조회.
- **Visual GC**: 지원되는 GC에서 세대·공간과 수거 활동을 더 자세히 관찰.

Visual GC의 세대 그림이 모든 GC의 실제 구조와 일치하거나 ZGC를 완전히 지원한다고 가정하지 않는다.
항목이 없거나 지원되지 않으면 기본 Monitor, MBeans, gc.log로 확인한다.

## 5. 연결이 안 될 때

1. 실습이 H0~H3 중 한 곳에서 실제로 대기 중인지 PID로 확인한다.
2. VisualVM과 실습을 같은 사용자 계정으로 실행한다. sudo로 실행하지 않는다.
3. `jcmd <PID> VM.version`으로 로컬 진단 연결을 확인한다.
4. JVM 실행 옵션에 `DisableAttachMechanism`, `PerfDisableSharedMem`이 추가되지 않았는지 확인한다.
5. 그래프 갱신 주기보다 충분히 기다리고, [공식 문제 해결 문서](https://visualvm.github.io/troubleshooting.html)를 확인한다.

[단계별 자동 진단 가이드](README.md)에서 파일 목록과 NMT 기준점 설정 방식을 확인할 수 있다.
