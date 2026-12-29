#!/usr/bin/env bash
set -euo pipefail
cd -- "$(dirname -- "${BASH_SOURCE[0]}")"

# 알고리즘별 전체 단계 진행과 실제 GC 선택 확인
for collector in serial parallel g1 zgc; do
    output=$(printf '\n\n\n\n' | bash run.sh "$collector")
    stages=$(printf '%s\n' "$output" | awk '/^\[[HST][0-9]\]/ {printf "%s ", $1}')
    [[ "$stages" == '[H0] [H1] [H2] [H3] ' ]]
    [[ "$output" == *'실습 완료.'* ]]
    if printf '%s\n' "$output" | grep -Eq 'heap used=|platform threads=|Heap 합계|NMT stack|메모리 막대|committed='; then
        echo 'FAIL: 메모리 사용량 자동 출력 발견' >&2
        exit 1
    fi
    run_dir=$(printf '%s\n' "$output" | awk -F= '/^RUN_DIR=/ {print $2}')
    [[ -s "$run_dir/java-version.txt" && -s "$run_dir/gc-options.txt" ]]
    for stage in H0 H1 H2 H3; do
        for suffix in heap nmt nmt-diff; do
            [[ -s "$run_dir/$stage-$suffix.txt" ]]
        done
        [[ ! -e "$run_dir/$stage-threads.txt" ]]
        grep -Fq 'Native Memory Tracking:' "$run_dir/$stage-nmt.txt"
        head -c 18 "$run_dir/$stage.hprof" | grep -Fq 'JAVA PROFILE 1.0'
    done
    grep -Fq 'Baseline taken' "$run_dir/H0-baseline.txt"
    dumps=("$run_dir"/*.hprof)
    [[ ${#dumps[@]} -eq 4 ]]
    if grep -Eq 'Heap Dump Initiated GC|Heap Inspection Initiated GC' "$run_dir/gc.log"; then
        echo 'FAIL: 자동 진단으로 인한 강제 GC 발견' >&2
        exit 1
    fi
    case "$collector" in
        serial)   expected='Using Serial' ;;
        parallel) expected='Using Parallel' ;;
        g1)       expected='Using G1' ;;
        zgc)      expected='Using The Z Garbage Collector' ;;
    esac
    grep -Fq "$expected" "$run_dir/gc.log"
    echo "PASS: $collector / Heap 4단계 진단·힙덤프 / GC 로그 ($run_dir)"
done

# 허용되지 않은 인수의 조기 종료 확인
if bash run.sh invalid >/dev/null 2>&1; then
    echo 'FAIL: 알 수 없는 GC 허용' >&2
    exit 1
else
    [[ $? -eq 2 ]]
fi
if bash run.sh g1 extra >/dev/null 2>&1; then
    echo 'FAIL: 추가 인수 허용' >&2
    exit 1
else
    [[ $? -eq 2 ]]
fi
bash run.sh --help >/dev/null
echo 'PASS: 잘못된 인수 거부 / 도움말'
