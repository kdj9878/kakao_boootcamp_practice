import com.sun.management.HotSpotDiagnosticMXBean;
import java.io.IOException;
import java.lang.management.ManagementFactory;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import javax.management.JMException;
import javax.management.ObjectName;

/**
 * Heap 실습의 HotSpot 진단 응답과 전체 객체 힙덤프를 단계별 파일로 저장한다.
 *
 * <p>저장 경로는 첫 수집 시 {@code lab.output.dir} 시스템 속성으로 결정한다.
 * 속성이 없으면 {@code observations/manual/} 아래에 고유한 실행 디렉터리를 생성한다.
 * 이후 단계는 같은 디렉터리를 사용하며 기존 파일은 덮어쓰지 않는다.
 * 단일 실습 실행에서 한 스레드가 순서대로 호출하는 용도이며 동시 호출을 지원하지 않는다.
 */
final class StageDiagnostics {
    private static Path directory;

    private StageDiagnostics() {
    }

    /**
     * 단계의 힙 정보, NMT 요약·차이, 힙덤프를 저장한 뒤 파일 경로를 출력한다.
     *
     * <p>H0에서 NMT 기준점을 설정하므로 H0~H3 순서로 각각 한 번 호출해야 한다.
     * NMT 비활성화 등 진단 명령이 반환한 안내도 가공 없이 텍스트 파일에 저장한다.
     * 힙덤프는 도달 불가능한 객체도 포함하며 사전 Full GC를 요청하지 않지만,
     * 자연 GC를 막지는 않고 덤프 중 실행 정지와 디스크 비용이 발생한다.
     * 실패 시 이미 생성된 파일은 남을 수 있다.
     *
     * @param stage 출력 파일의 고유한 접두사인 실습 단계 이름 ({@code H0}~{@code H3})
     * @throws IOException 경로·파일 생성, 진단 명령 호출 또는 힙덤프 저장에 실패한 경우.
     *         같은 단계의 파일이 이미 존재하는 경우도 포함한다.
     */
    static void capture(String stage) throws IOException {
        if (directory == null) {
            String configured = System.getProperty("lab.output.dir");
            if (configured == null) {
                Path parent = Files.createDirectories(Path.of("observations", "manual"));
                directory = Files.createTempDirectory(parent, "run-").toAbsolutePath();
            } else {
                directory = Files.createDirectories(Path.of(configured)).toAbsolutePath();
            }
            System.out.println("자동 진단 저장 경로: " + directory);
        }

        if (stage.equals("H0")) {
            save(stage, "baseline", "vmNativeMemory", "baseline");
        }
        save(stage, "heap", "gcHeapInfo");
        save(stage, "nmt", "vmNativeMemory", "summary", "scale=KB");
        save(stage, "nmt-diff", "vmNativeMemory", "summary.diff", "scale=KB");

        Path dump = directory.resolve(stage + ".hprof");
        // live=false는 GC.heap_dump -all과 같은 전체 객체 덤프 방식
        ManagementFactory.getPlatformMXBean(HotSpotDiagnosticMXBean.class)
                .dumpHeap(dump.toString(), false);
        if (!Files.isRegularFile(dump) || Files.size(dump) == 0) {
            throw new IOException("힙덤프 생성 실패: " + dump);
        }
        System.out.println("진단 저장 완료: " + directory.resolve(stage + "-*.txt"));
        System.out.println("힙덤프 저장 완료: " + dump);
    }

    private static void save(String stage, String suffix, String operation,
                             String... arguments) throws IOException {
        try {
            // 외부 프로세스 연결 없이 현재 JVM에 jcmd와 동일한 진단 명령 실행
            String result = (String) ManagementFactory.getPlatformMBeanServer().invoke(
                    new ObjectName("com.sun.management:type=DiagnosticCommand"), operation,
                    new Object[] {arguments}, new String[] {String[].class.getName()});
            Files.writeString(directory.resolve(stage + "-" + suffix + ".txt"), result,
                    StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE);
        } catch (JMException e) {
            throw new IOException(stage + " 진단 명령 실패: " + operation, e);
        }
    }
}
