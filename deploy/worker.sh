#!/usr/bin/env bash
# AI 워커 배포 (EC2에서 실행). AI 저장소를 받아 워커 이미지를 만들고 워커 3개(OCR·교열·DAISY)를 다시 띄운다.
#   ./deploy/worker.sh            AI 저장소 main 최신으로 배포
#   ./deploy/worker.sh <커밋>      그 커밋으로 (되돌리기. 배포 때 출력되는 "이전 커밋" 값)
#   ./deploy/worker.sh stop       워커 3개를 멈추고 지운다 (서버 api는 그대로)
# 서버(api) 배포는 ./deploy/deploy.sh. 둘은 서로 건드리지 않는다.
set -euo pipefail
cd "$(dirname "$0")/.."

COMPOSE="docker compose -f docker-compose.prod.yml --profile workers"
WORKERS="worker-ocr worker-proof worker-daisy"
AI_DIR="${AI_DIR:-$HOME/AI}"
# AI 저장소도 private → 읽기 전용 배포 키를 따로 쓴다 (~/.ssh/config의 github-ai, 가이드 15절)
AI_REPO="${AI_REPO:-git@github-ai:Day-s-eye/AI.git}"
TARGET="${1:-main}"

fail() { echo "❌ $*" >&2; exit 1; }

if [ "$TARGET" = "stop" ]; then
  $COMPOSE stop $WORKERS
  $COMPOSE rm -f $WORKERS
  echo "✅ 워커 3개를 멈췄습니다"
  exit 0
fi

# 설정 확인: .env(DB·S3 값)와 worker.env(AI 키)
[ -f .env ] || fail ".env가 없습니다 (가이드 8단계)"
[ -f worker.env ] || fail "worker.env가 없습니다. cp worker.env.example worker.env 후 키를 채우세요 (가이드 15절)"
[ "$(stat -c %a worker.env)" = "600" ] || fail "worker.env 권한이 600이 아닙니다: chmod 600 worker.env"
for key in GCV_API_KEY LLM_API_KEY; do
  grep -Eq "^${key}=.+" worker.env || fail "worker.env에 ${key} 값이 없습니다"
done

# 이미지 이름: .env의 WORKER_IMAGE (비우면 compose 기본값과 같은 days-eye-worker:latest)
IMAGE=$(grep -E '^WORKER_IMAGE=' .env | tail -1 | cut -d= -f2- | tr -d "'\"" || true)
IMAGE="${IMAGE:-days-eye-worker:latest}"

# AI 저장소 받기
if [ ! -d "$AI_DIR/.git" ]; then
  git clone -q "$AI_REPO" "$AI_DIR" || fail "AI 저장소를 받지 못했습니다. 배포 키(github-ai)를 확인하세요 (가이드 15절)"
fi
PREVIOUS=$(git -C "$AI_DIR" rev-parse --short HEAD)
git -C "$AI_DIR" fetch --prune -q origin
if git -C "$AI_DIR" show-ref --verify --quiet "refs/remotes/origin/$TARGET"; then
  git -C "$AI_DIR" checkout -q "$TARGET"
  git -C "$AI_DIR" pull -q --ff-only origin "$TARGET"
else
  git -C "$AI_DIR" checkout -q --detach "$TARGET"
fi
CURRENT=$(git -C "$AI_DIR" rev-parse --short HEAD)
echo "AI 저장소 이전 커밋: $PREVIOUS → 배포할 커밋: $CURRENT ($(git -C "$AI_DIR" log -1 --format=%s))"

# 이미지 빌드: 폴더를 빌드 컨텍스트로 넘긴다 (표준 입력으로 넘기면 교열 파일이 빠짐, AI 팀 안내). 인터넷 필요
echo "워커 이미지 빌드 중: $IMAGE (처음은 몇 분 걸립니다)"
docker build -f "$AI_DIR/worker/Dockerfile" -t "$IMAGE" "$AI_DIR"

$COMPOSE up -d $WORKERS

echo -n "워커가 뜨기를 기다리는 중 (20초)"
for _ in $(seq 1 10); do echo -n "."; sleep 2; done
echo

RUNNING=$($COMPOSE ps --status running --services)
BROKEN=""
for w in $WORKERS; do
  echo "$RUNNING" | grep -qx "$w" || BROKEN="$BROKEN $w"
done
if [ -n "$BROKEN" ]; then
  echo "❌ 떠 있지 않은 워커:$BROKEN. 최근 로그:" >&2
  for w in $BROKEN; do $COMPOSE logs --tail 40 "$w" >&2; done
  echo >&2
  echo "되돌리려면: ./deploy/worker.sh $PREVIOUS" >&2
  exit 1
fi

for w in $WORKERS; do
  echo "── $w"; $COMPOSE logs --tail 3 "$w"
done
echo
free -h
docker stats --no-stream
docker image prune -f >/dev/null
echo "✅ 워커 배포 완료 (AI $CURRENT). 되돌리려면: ./deploy/worker.sh $PREVIOUS"
