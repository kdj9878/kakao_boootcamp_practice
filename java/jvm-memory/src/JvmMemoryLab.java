import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.util.ArrayList;
import java.util.List;

/**
 * 힙의 객체 생성, 참조 제거, GC에 따른 메모리 변화를 관찰하는 실습 프로그램.
 *
 * <p>JDK 21 HotSpot 환경에서 실행하며, 각 관찰 단계는 표준 입력으로 한 줄을 입력해야 진행된다.
 * 약 32 MiB의 배열을 보관한 뒤 참조를 제거하고 GC를 요청한다.
 * GC 요청이 실제 수거를 보장하지 않으므로 GC 로그와 진단 도구로 결과를 확인해야 한다.
 * 각 단계의 진단 결과와 힙덤프를 자동 저장하며, 메모리 상태는 VisualVM으로 관찰한다.
 * 실행 옵션과 단계별 관찰 방법은 실습 디렉터리의 {@code README.md}를 따른다.
 */
public final class JvmMemoryLab {
    private static final BufferedReader INPUT =
            new BufferedReader(new InputStreamReader(System.in));
    private static final int BLOCK_BYTES = 256 * 1024;
    private static final int BLOCK_COUNT = 128;
    // 관찰 중 배열 수거를 막기 위한 강한 참조 유지
    private static volatile List<byte[]> retained;

    private JvmMemoryLab() {
    }

    /**
     * 힙 객체의 생성, 참조 제거, GC 요청을 H0~H3 순서로 실행한다.
     *
     * <p>표준 입력이 종료되거나 진단 결과 저장에 실패하면 실습을 중단한다.
     * 각 단계의 진단 파일·힙덤프 저장이 끝난 뒤 입력을 기다린다.
     * NMT 요약·차이를 관찰하려면 JVM 시작 시 {@code -XX:NativeMemoryTracking=summary} 또는
     * {@code detail}로 NMT를 활성화해야 한다.
     *
     * @param args 사용하지 않는 명령행 인수
     * @throws IOException 표준 입력 종료, 입력 읽기 실패 또는 진단 결과 저장에 실패한 경우
     */
    public static void main(String[] args) throws IOException {
        System.out.println("JvmMemoryLab / PID=" + ProcessHandle.current().pid());
        System.out.println("단계별 진단·힙덤프를 자동 저장합니다. VisualVM으로 관찰 후 Enter로 진행하세요.");
        heapLab();
        System.out.println("실습 완료. GC 로그와 단계별 관찰값을 비교하세요.");
    }

    private static void heapLab() throws IOException {
        pause("H0", "힙 초기 상태. NMT baseline을 자동 설정합니다.");
        allocateRetained();
        pause("H1", "byte[256 KiB] 128개, 총 32 MiB의 payload를 보관 중입니다.");
        retained = null;
        pause("H2", "강한 참조를 제거했습니다. 아직 명시적 GC 요청은 하지 않았습니다.");
        System.out.println("System.gc() 요청. 완료 여부는 gc.log와 힙 수치로 확인하세요.");
        System.gc();
        pause("H3", "GC 요청 후 상태. 필요하면 다른 터미널에서 GC.run을 실행하세요.");
    }

    /**
     * 관찰 대상 배열을 생성하고 강한 참조를 유지하여 명시적으로 참조를 제거할 때까지 수거를 막는다.
     * 총 32 MiB는 배열 payload의 합이며 배열 헤더나 리스트의 메모리 비용은 포함하지 않는다.
     */
    private static void allocateRetained() {
        List<byte[]> blocks = new ArrayList<>(BLOCK_COUNT);
        for (int i = 0; i < BLOCK_COUNT; i++) {
            byte[] block = new byte[BLOCK_BYTES];
            // 배열 payload 사용을 위한 4 KiB 간격의 쓰기
            for (int offset = 0; offset < block.length; offset += 4096) {
                block[offset] = (byte) (i + 1);
            }
            blocks.add(block);
        }
        retained = blocks;
    }

    /**
     * 단계 진단을 먼저 저장한 뒤 표준 입력 한 줄을 기다린다.
     * 입력 종료를 정상 진행으로 처리하지 않으며, 저장 실패 시 입력 대기에 진입하지 않는다.
     *
     * @param stage 진단 파일의 접두사로 사용하는 고유한 단계 이름
     * @param description 관찰 전에 출력할 단계 설명
     * @throws IOException 진단 저장, 입력 읽기에 실패하거나 표준 입력이 종료된 경우
     */
    private static void pause(String stage, String description) throws IOException {
        System.out.printf("%n[%s] %s%n", stage, description);
        StageDiagnostics.capture(stage);
        System.out.println("관찰 대기 / Enter로 다음 단계");
        if (INPUT.readLine() == null) {
            throw new IOException("표준 입력이 종료되었습니다. 대화 가능한 터미널에서 실행하세요.");
        }
    }
}
