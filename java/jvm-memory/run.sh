#!/usr/bin/env bash
set -euo pipefail

usage() {
    echo "사용법: $0 [serial|parallel|g1|zgc] (기본값: g1, JDK 21 HotSpot)"
}

if [[ $# -gt 1 ]]; then
    usage >&2
    exit 2
fi

collector=${1:-g1}
case "$collector" in
    serial)   gc_options=(-XX:+UseSerialGC) ;;
    parallel) gc_options=(-XX:+UseParallelGC) ;;
    g1)       gc_options=(-XX:+UseG1GC) ;;
    zgc)      gc_options=(-XX:+UseZGC -XX:+ZGenerational) ;;
    -h|--help) usage; exit 0 ;;
    *) usage >&2; exit 2 ;;
esac

cd -- "$(dirname -- "${BASH_SOURCE[0]}")"
mkdir -p out
javac -encoding UTF-8 -d out src/*.java
mkdir -p "observations/$collector"
run_dir=$(mktemp -d "observations/$collector/run-XXXXXXXX")

java -version > "$run_dir/java-version.txt" 2>&1
printf '%s\n' "${gc_options[@]}" > "$run_dir/gc-options.txt"
printf 'GC=%s\nRUN_DIR=%s\n' "$collector" "$run_dir"
echo "단계별 진단·힙덤프를 자동 저장합니다. GC 로그: $run_dir/gc.log"

exec java -Xms32m -Xmx128m \
    "${gc_options[@]}" \
    -XX:+StartAttachListener \
    -XX:NativeMemoryTracking=summary \
    "-Dlab.output.dir=$run_dir" \
    "-Xlog:gc*:file=$run_dir/gc.log:time,uptime,level,tags" \
    -cp out JvmMemoryLab
