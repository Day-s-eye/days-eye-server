#!/usr/bin/env bash
# 상태 확인 (cron이 1분마다 실행): /api/v1/health가 3번 연속 실패하면 메일, 다시 살아나면 복구 메일.
# 메일은 .env의 MAIL_USERNAME·MAIL_PASSWORD(Gmail 앱 비밀번호)로 ALERT_EMAIL(쉼표로 여러 명)에게 보낸다.
# crontab 등록 (가이드 12단계):
#   * * * * * /home/ec2-user/days-eye-server/deploy/health-check.sh >> /home/ec2-user/health-check.log 2>&1
set -u
DIR="$(cd "$(dirname "$0")/.." && pwd)"
ENV_FILE="$DIR/.env"
STATE_FILE="/tmp/days-eye-health.state"
HEALTH_URL="${HEALTH_URL:-http://localhost/api/v1/health}"
THRESHOLD=3

# .env에서 값 하나 읽기 (source로 읽으면 DB_URL의 & 같은 문자가 셸 명령으로 해석되므로 쓰지 않는다)
env_value() {
  grep -E "^$1=" "$ENV_FILE" | tail -1 | cut -d= -f2- | sed -e "s/^'\(.*\)'$/\1/" -e 's/^"\(.*\)"$/\1/'
}

send_mail() {
  local subject="$1" body="$2" user pass to rcpts=()
  user=$(env_value MAIL_USERNAME); pass=$(env_value MAIL_PASSWORD); to=$(env_value ALERT_EMAIL)
  if [ -z "$user" ] || [ -z "$pass" ] || [ -z "$to" ]; then
    echo "$(date -u +%FT%TZ) 메일 설정(MAIL_USERNAME, MAIL_PASSWORD, ALERT_EMAIL)이 없어 알림을 보내지 못함"
    return
  fi
  IFS=',' read -ra list <<< "$to"
  for r in "${list[@]}"; do rcpts+=(--mail-rcpt "$(echo "$r" | xargs)"); done
  printf 'From: %s\r\nTo: %s\r\nSubject: =?UTF-8?B?%s?=\r\nMIME-Version: 1.0\r\nContent-Type: text/plain; charset=UTF-8\r\n\r\n%s\r\n' \
    "$user" "$to" "$(printf '%s' "$subject" | base64 | tr -d '\n')" "$body" |
    curl -sS --ssl-reqd --url "smtp://smtp.gmail.com:587" --user "$user:$pass" \
      --mail-from "$user" "${rcpts[@]}" --upload-file - ||
    echo "$(date -u +%FT%TZ) 알림 메일 발송 실패"
}

failures=0; alerted=no
[ -f "$STATE_FILE" ] && read -r failures alerted < "$STATE_FILE"

if response=$(curl -fsS -m 5 "$HEALTH_URL" 2>&1); then
  if [ "$alerted" = yes ]; then
    echo "$(date -u +%FT%TZ) 복구됨: $response"
    send_mail "[Day's eye] 서버 복구" "서버가 다시 응답합니다 ($(date '+%F %T %Z')).
$response"
  fi
  echo "0 no" > "$STATE_FILE"
else
  failures=$((failures + 1))
  echo "$(date -u +%FT%TZ) 실패 ${failures}회: $response"
  if [ "$failures" -ge "$THRESHOLD" ] && [ "$alerted" = no ]; then
    send_mail "[Day's eye] 서버 응답 없음" "/api/v1/health가 ${failures}번 연속 실패했습니다 ($(date '+%F %T %Z')).
마지막 응답: $response

EC2에서 확인: cd ~/days-eye-server && docker compose -f docker-compose.prod.yml ps && docker compose -f docker-compose.prod.yml logs --tail 100 api"
    alerted=yes
  fi
  echo "$failures $alerted" > "$STATE_FILE"
fi
