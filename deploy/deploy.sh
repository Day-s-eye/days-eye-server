#!/usr/bin/env bash
# 배포·되돌리기 (EC2에서 실행). git으로 코드를 맞추고 api 컨테이너를 다시 빌드해 띄운 뒤 /health로 확인한다.
#   ./deploy/deploy.sh            main 최신으로 배포
#   ./deploy/deploy.sh <커밋>      그 커밋으로 되돌리기 (배포 때 출력되는 "이전 커밋" 값)
# 주의: 새 DB 마이그레이션(V3__ 등)이 이미 적용된 뒤에는 그 이전 코드로 되돌리면 서버가 시작하지 않는다 (가이드 참고).
set -euo pipefail
cd "$(dirname "$0")/.."

COMPOSE="docker compose -f docker-compose.prod.yml"
TARGET="${1:-main}"
HEALTH_URL="http://localhost/api/v1/health"

if [ ! -f .env ]; then
  echo "❌ .env가 없습니다. .env.example을 복사해 값을 채우세요 (가이드 8단계)" >&2
  exit 1
fi
if [ "$(stat -c %a .env)" != "600" ]; then
  echo "❌ .env 권한이 600이 아닙니다: chmod 600 .env" >&2
  exit 1
fi

PREVIOUS=$(git rev-parse --short HEAD)
git fetch --prune -q origin
if git show-ref --verify --quiet "refs/remotes/origin/$TARGET"; then
  git checkout -q "$TARGET"
  git pull -q --ff-only origin "$TARGET"
else
  git checkout -q --detach "$TARGET"
fi
CURRENT=$(git rev-parse --short HEAD)
echo "이전 커밋: $PREVIOUS → 배포할 커밋: $CURRENT ($(git log -1 --format=%s))"

$COMPOSE up -d --build api

echo -n "서버가 뜨기를 기다리는 중 (최대 3분)"
for _ in $(seq 1 60); do
  if curl -fsS -m 3 "$HEALTH_URL" >/dev/null 2>&1; then
    echo
    echo "✅ 배포 완료: $(curl -s "$HEALTH_URL")"
    docker image prune -f >/dev/null
    exit 0
  fi
  echo -n "."
  sleep 3
done

echo
echo "❌ 3분 안에 /health가 응답하지 않았습니다. 최근 로그:" >&2
$COMPOSE logs --tail 80 api >&2
echo >&2
echo "되돌리려면: ./deploy/deploy.sh $PREVIOUS" >&2
exit 1
