#!/usr/bin/env bash
# 성능 측정 중 메모리·CPU 기록 (EC2에서 실행). Ctrl+C로 멈추면 최댓값을 요약한다.
#   ./deploy/perf/monitor.sh        5초마다
#   ./deploy/perf/monitor.sh 10     10초마다
set -uo pipefail

INTERVAL="${1:-5}"
OUT="$HOME/perf_$(TZ=Asia/Seoul date +%m%d_%H%M).log"

summary() {
  echo
  echo "── 요약 ($OUT)"
  awk '
    function mib(v) {  # 431.2MiB, 1.1GiB, 512kB → MiB
      if (v ~ /GiB$/) return v * 1024
      if (v ~ /MiB$/) return v + 0
      if (v ~ /[kK]i?B$/) return v / 1024
      return v / 1048576
    }
    $1 == "M" { n++; if (min_avail == "" || $4 < min_avail) min_avail = $4
                if ($3 > max_used) max_used = $3; if ($5 > max_swap) max_swap = $5 }
    $1 == "C" { m = mib($5); c = $4; sub(/%$/, "", c)
                if (m > mem[$3]) mem[$3] = m; if (c + 0 > cpu[$3]) cpu[$3] = c + 0 }
    END {
      printf "샘플 %d개\n", n
      printf "시스템  최대 사용 %d MiB / 최소 여유(available) %d MiB / 최대 스왑 %d MiB\n", max_used, min_avail, max_swap
      for (k in mem) printf "%-28s 최대 메모리 %7.1f MiB   최대 CPU %6.1f%%\n", k, mem[k], cpu[k]
    }' "$OUT"
  exit 0
}
trap summary INT TERM

echo "기록 파일: $OUT (${INTERVAL}초마다, 멈추려면 Ctrl+C)"
echo "# M 시각 사용MiB 여유MiB 스왑MiB / C 시각 컨테이너 CPU 메모리" > "$OUT"
while true; do
  T=$(TZ=Asia/Seoul date +%H:%M:%S)  # 서울 시각 (report.sh와 맞춤)
  free -m | awk -v t="$T" '/^Mem:/ {u=$3; a=$7} /^Swap:/ {s=$3} END {print "M", t, u, a, s}' | tee -a "$OUT"
  docker stats --no-stream --format '{{.Name}} {{.CPUPerc}} {{.MemUsage}}' |
    awk -v t="$T" '{print "C", t, $1, $2, $3}' | tee -a "$OUT"
  sleep "$INTERVAL"
done
