#!/usr/bin/env bash
# 성능 측정 집계 (EC2에서 실행). 운영 DB에서 읽기만 한다.
#   ./deploy/perf/report.sh <책 id>
# DB 주소·계정은 .env의 DB_URL·DB_USERNAME·DB_PASSWORD를 쓴다 (비밀번호는 화면·명령줄에 나오지 않음)
set -euo pipefail
cd "$(dirname "$0")/../.."

fail() { echo "❌ $*" >&2; exit 1; }

BOOK="${1:-}"
[[ "$BOOK" =~ ^[0-9]+$ ]] || fail "책 id를 숫자로 주세요: ./deploy/perf/report.sh 3"
[ -f .env ] || fail ".env가 없습니다"

val() { grep -E "^$1=" .env | tail -1 | cut -d= -f2- | sed -e "s/^'\(.*\)'$/\1/" -e 's/^"\(.*\)"$/\1/'; }

DB_URL=$(val DB_URL)
# jdbc:mysql://호스트:포트/DB이름?옵션
[[ "$DB_URL" =~ ^jdbc:mysql://([^:/]+)(:([0-9]+))?/([^?]+) ]] || fail ".env의 DB_URL 형식을 읽지 못했습니다"
HOST="${BASH_REMATCH[1]}"
PORT="${BASH_REMATCH[3]:-3306}"
DB="${BASH_REMATCH[4]}"
USER_NAME=$(val DB_USERNAME)

# 비밀번호는 권한 600 임시 파일로 넘긴다 (명령줄·환경변수에 남기지 않음)
CNF=$(mktemp)
trap 'rm -f "$CNF"' EXIT
chmod 600 "$CNF"
printf '[client]\npassword="%s"\n' "$(val DB_PASSWORD | sed 's/\\/\\\\/g; s/"/\\"/g')" > "$CNF"

echo "책 $BOOK 집계 (DB $HOST/$DB, 시각은 서울 기준)"
{ echo "SET @book = $BOOK;"; cat deploy/perf/report.sql; } |
  docker run --rm -i -v "$CNF:/perf.cnf:ro" mysql:8.4 \
    mysql --defaults-extra-file=/perf.cnf -h "$HOST" -P "$PORT" -u "$USER_NAME" \
          --ssl-mode=REQUIRED --default-character-set=utf8mb4 -t "$DB"
