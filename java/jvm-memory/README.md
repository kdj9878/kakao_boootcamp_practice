# JVM 메모리 관찰 실습

JDK 21 HotSpot에서 **객체 생성 → 참조 제거 → GC** 순서로 Heap 변화를 관찰한다.
외부 라이브러리나 빌드 도구는 필요 없다. 예상 소요 시간은 20~30분이다.

그래프로 관찰하려면 **[VisualVM 실습 가이드](VISUALVM.md)**부터 진행한다.
터미널에서는 Enter로 단계를 넘기고, VisualVM의 Monitor와 힙덤프에서 변화를 확인한다.

## 1. 준비 및 실행

터미널 A에서 프로젝트 루트를 기준으로 실습 디렉터리로 이동한다.

```bash
cd java/jvm-memory
```

이후 명령은 모두 이 README가 있는 실습 디렉터리에서 실행한다.

```bash
java -version
javac -version
bash run.sh serial
```

`bash run.sh parallel`, `bash run.sh g1`, `bash run.sh zgc`로 GC를 선택한다.
인수가 없으면 G1을 사용한다. `bash run.sh --help`로 사용법을 확인한다.
스크립트는 소스를 컴파일하고 매번 새로운 JVM을 실행한다. 프로젝트 루트에서는
`bash java/jvm-memory/run.sh serial`로 실행해도 된다.

PATH의 `java`와 `javac`를 사용하므로 둘 다 같은 JDK 21을 가리키도록 설정한다.
ZGC는 JDK 21의 **세대형 ZGC**를 사용한다. 다른 JDK 버전이나 미지원 배포판에서는
옵션 오류가 발생할 수 있으며, 다른 GC로 자동 전환하지 않는다.

모든 알고리즘에 다음 조건을 동일하게 적용한다.

- `-Xms32m`, `-Xmx128m`: 초기 힙과 최대 힙 크기. 고정 크기로 두지 않아 committed 변화도 볼 수 있다.
- `StartAttachListener`: 시작부터 진단 연결용 리스너를 준비한다. 이 리스너도 JVM 전체 스레드 수에 포함될 수 있다.
- `NativeMemoryTracking=summary`: JVM 시작 시 NMT를 켠다. 관찰용 설정이며 추적 오버헤드가 있다.
- `-Xlog:gc*`: 실행별 디렉터리의 `gc.log`에 GC 발생 시점과 전후 힙 상태를 기록한다.

매번 `observations/<GC>/run-XXXXXXXX/`를 새로 만들므로 기존 로그를 덮어쓰지 않는다.
이 디렉터리에 `gc.log`, `java-version.txt`, `gc-options.txt`와 단계별 진단 결과를 저장한다.
**PID나 RUN_DIR을 직접 설정하거나 jcmd를 따로 실행할 필요가 없다.**
각 단계에서 자동 수집을 완료한 뒤 저장 경로를 출력하고 Enter 입력을 기다린다.

### 단계별 자동 수집 파일

아래 `H0` 대신 현재 단계 이름이 붙는다. H0~H3의 4개 단계 모두 수집한다.

| 파일 | 내용 / 대응하는 진단 명령 |
| --- | --- |
| `H0-heap.txt` | `GC.heap_info`: 힙 사용·확보 상태 |
| `H0-nmt.txt` | `VM.native_memory summary scale=KB`: NMT 영역별 상태 |
| `H0-nmt-diff.txt` | `VM.native_memory summary.diff scale=KB`: 기준점 대비 변화 |
| `H0.hprof` | 도달 불가능한 객체도 포함한 전체 객체 힙덤프 |
| `H0-baseline.txt` | H0에서 NMT 기준점 자동 설정 결과 |

NMT 기준점은 H0에서 자동 설정한다. H1~H3의 diff는 모두 H0 대비다. 각 단계에서는 텍스트 진단을 먼저 저장하고 힙덤프를 저장한다.
터미널에는 메모리 사용량 막대 대신 단계와 저장 경로만 안내한다.

진단은 현재 JVM 내부에서 jcmd와 동일한 HotSpot 진단 명령을 호출한다.
힙덤프는 `HotSpotDiagnosticMXBean.dumpHeap(path, false)`를 사용한다.
`GC.heap_dump -all`과 같은 전체 객체 방식으로 사전 Full GC를 요청하지 않으며,
실제로 수거 가능한 객체도 덤프에 남을 수 있다. 자연 GC까지 막는 것은 아니다.

덤프는 실행을 잠시 멈추고 디스크를 사용한다. 실행마다 4개가 생성되어 기록이 누적되므로
더 이상 필요 없는 실행 디렉터리는 직접 정리한다. 측정 시점도 텍스트 파일과 덤프 사이에
차이가 있으며, 진단 자체의 클래스 로딩·할당 비용도 있다. 이 모드는 성능 벤치마크용이 아니다.
저장 권한·디스크 공간·진단 명령 문제로 실패하면 오류를 표시하고 실습을 중단한다.

스크립트 없이 직접 실행해도 `observations/manual/run-.../`을 자동 생성한다.
이때 NMT를 켜지 않았다면 NMT 파일에는 비활성화 안내가 기록된다. 일반 실습은 위 스크립트를 사용한다.

## 2. Heap: 보관 → 참조 제거 → GC

| 단계 | 프로그램 상태 | 예상 관찰 |
| --- | --- | --- |
| H0 | 배열 생성 전 | 초기 힙 사용량 |
| H1 | 256 KiB 배열 128개를 강한 참조로 보관 | 약 32 MiB payload와 객체 부가 비용이 힙에 남음 |
| H2 | 배열 리스트를 가리키던 참조 제거 | 수거 가능해졌지만 사용량이 즉시 감소한다는 보장은 없음 |
| H3 | `System.gc()` 요청 후 | 실제 GC가 수행됐다면 힙 사용량 감소 |

H0~H3에서 파일은 자동 생성된다. VisualVM의 Monitor 그래프와 단계별 `*-heap.txt`를 비교한다.
H2에서는 추가 GC 요청을 하지 않는다. H3에서 코드가 `System.gc()`를 요청한다.
실제 수행 여부와 전후 힙 상태는 `gc.log`에서 확인한다.

힙덤프는 VisualVM의 **File → Load**에서 해당 실행 디렉터리의 `H1.hprof` 등을 열어 본다.
`H1.hprof`에서 배열과 리스트의 참조 경로를 관찰하고, `H2.hprof`에서는 참조 제거 후 상태를 비교한다.
전체 객체 덤프이므로 배열이 존재한다고 해서 강한 참조로 유지 중이라고 단정하지 않는다.
VisualVM도 도달 불가능한 객체를 별도 처리하거나 기본 보기에서 제외할 수 있어 원본 덤프의 전체 객체 수와
화면에 보이는 수가 다를 수 있다. 필요하면 분석 도구의 unreachable 객체 처리 옵션을 확인한다.

**해석:** Heap의 `used`를 일차 지표로 본다. NMT의 `Java Heap`은 reserved/committed를 보여주며 살아 있는 객체 크기를 직접 보여주지 않는다.
H1 사용량 증가는 정확히 32 MiB일 필요가 없다. 배열 헤더, 정렬, 프로그램 자체 할당, 중간 GC도 영향을 준다.
H2에서도 자연 GC가 일어날 수 있다. 참조 제거 자체가 메모리를 즉시 해제한 것으로 해석하지 않는다.

## 3. 관찰표

수치를 비교할 때 단위를 통일한다. MiB는 1,048,576바이트다.

| 단계 | Heap used | Heap committed | NMT Java Heap reserved / committed | 참조·GC 관찰 |
| --- | --- | --- | --- | --- |
| H0 | | | | |
| H1 | | | | |
| H2 | | | | |
| H3 | | | | |

## 4. 해석 시 주의점

- `used`: 해당 영역에서 사용 중인 양. 힙 used에는 아직 수거되지 않은 객체도 포함된다.
- `committed`: JVM이 사용할 수 있도록 확보한 양. 힙 used와 다르다.
- `reserved`: 예약한 가상 주소 공간. 물리 메모리 사용량이 아니다.
- RSS: OS에서 보는 상주 메모리. NMT committed와 같은 값이 아니다.
- GC로 객체를 수거해도 committed나 RSS가 바로 줄어들지는 않는다.
- NMT는 JVM이 추적하는 네이티브 메모리를 보여주며 모든 네이티브 할당을 포괄하지 않는다.
- NMT, VisualVM, 힙덤프 등 진단 도구에도 비용이 있다. 절대값보다 단계별 변화를 비교한다.
- `GC.class_histogram`처럼 GC를 유발할 수 있는 추가 명령은 H2 관찰 중 사용하지 않는다.

## 5. GC 알고리즘별 비교·관찰

아래 명령을 하나씩 실행하고, 각 실행에서 H0~H3 관찰을 마친 뒤 다음 알고리즘으로 넘어간다.
실행별 디렉터리가 자동 분리되고 NMT 기준점도 자동 설정된다. VisualVM에서는 새 PID의 JVM을 연다.

```bash
bash run.sh serial
bash run.sh parallel
bash run.sh g1
bash run.sh zgc
```

### 알고리즘별 관찰 포인트

| GC | 적용 옵션 | GC 로그에서 확인할 내용 |
| --- | --- | --- |
| Serial | `-XX:+UseSerialGC` | 단일 GC 작업 스레드, Young/Full GC의 정지 구간 |
| Parallel | `-XX:+UseParallelGC` | 여러 GC 작업 스레드, Young/Full GC의 정지 구간 |
| G1 | `-XX:+UseG1GC` | 리전·Eden·Survivor·Old 변화, evacuation pause와 concurrent cycle |
| 세대형 ZGC | `-XX:+UseZGC -XX:+ZGenerational` | Young/Old 세대, 짧은 Pause 구간과 Concurrent 구간의 분리 |

Serial과 Parallel은 애플리케이션을 멈추고 수거한다. G1과 ZGC는 일부 작업을 애플리케이션과 동시에 수행한다.
G1도 정지 구간이 있고, ZGC도 짧은 정지 구간이 있다. Parallel의 여러 GC 스레드를
애플리케이션과의 동시 실행으로 해석하지 않는다. [JDK 21 GC 안내](https://docs.oracle.com/en/java/javase/21/gctuning/available-collectors.html)

로그 첫 부분의 `Using Serial`, `Using Parallel`, `Using G1`, `Using The Z Garbage Collector`로 선택 결과를 확인한다.
로그의 세부 표현과 GC 발생 횟수는 환경에 따라 달라진다. 이 짧은 실습에서 G1의 mixed GC나
모든 알고리즘의 각 수거 단계가 반드시 발생하는 것은 아니다.

### 같은 단계에서 비교하기

1. H0에서 초기 heap used/committed와 NMT `GC` 항목을 확인한다.
2. H1에서 약 32 MiB payload 보관 후 used와 committed가 어떻게 변했는지 비교한다.
3. H2에서는 추가 GC 요청 없이 사용량과 자연 GC 발생 여부를 기록한다.
4. H3에서는 `System.gc()` 관련 로그와 실제 수거 후 힙 사용량을 확인한다.

각 단계의 `*-heap.txt`, `*-nmt.txt`, `*.hprof`, `gc.log`가 자동 저장되므로 실행별 파일을 비교한다.

NMT의 `GC` 항목은 주로 GC 자료구조의 비용을 보여주므로 수거기의 모든 비용을 뜻하지 않는다.

### 비교 기록표

| 항목 | Serial | Parallel | G1 | 세대형 ZGC |
| --- | --- | --- | --- | --- |
| H0 used / committed | | | | |
| H1 used / committed | | | | |
| H2 used / 자연 GC 여부 | | | | |
| H3 수거 확인 후 used / committed | | | | |
| 관찰한 Pause 시간과 GC 원인 | | | | |
| 관찰한 Concurrent 구간 | | | | |
| H0 NMT GC committed | | | | |

ZGC의 전체 cycle 시간에는 애플리케이션과 동시에 진행한 시간이 포함된다.
전체 cycle 시간과 다른 GC의 정지 시간을 직접 비교하지 않는다. 명시적 GC 요청도
알고리즘에 따라 Full GC 또는 concurrent cycle 등으로 나타날 수 있다.
H3 진입 시 수거가 끝나지 않았다면 로그에서 완료를 확인한 후 다시 힙을 조회한다.

**이 실습은 메모리 구조와 로그 해석용이다.** 128 MiB 힙과 작은 단발성 부하는 성능 순위를
정하기에 부족하고, Enter 대기 시간·진단 명령·NMT도 결과에 영향을 준다.
성능 비교가 필요하면 별도 부하 실습에서 할당률·살아 있는 객체량·힙 크기를 고정하고,
워밍업 후 반복 측정한 처리량과 지연 분포를 비교한다.

## 6. 실행 스크립트 검증

```bash
bash verify.sh
```

네 알고리즘을 순차 실행하여 Heap 4단계 완료, 실제 GC 선택 로그와 잘못된 인수 거부를 확인한다.
단계별 진단 파일과 실행당 4개 HPROF 힙덤프의 생성, 스레드 덤프가 생성되지 않는지도 확인한다.
덤프 때문에 추가 Full GC가 요청되지 않았는지 GC 로그로 확인하며, 터미널에는 사용량 막대가 없는지도 검사한다.
검증용 실행도 `observations/<GC>/` 아래에 별도 기록을 남긴다.

## 참고 문서

- [JDK 21 jcmd 명령과 영향](https://docs.oracle.com/en/java/javase/21/docs/specs/man/jcmd.html)
- [HotSpot Native Memory Tracking](https://docs.oracle.com/en/java/javase/21/vm/native-memory-tracking.html)
- [JDK 21 GC 종류와 선택 기준](https://docs.oracle.com/en/java/javase/21/gctuning/available-collectors.html)
- [MemoryUsage: used·committed·max](https://docs.oracle.com/en/java/javase/21/docs/api/java.management/java/lang/management/MemoryUsage.html)

- [HotSpotDiagnosticMXBean 힙덤프 API](https://docs.oracle.com/en/java/javase/21/docs/api/jdk.management/com/sun/management/HotSpotDiagnosticMXBean.html)
