#!/usr/bin/env bash
# EC2(Ubuntu Server 26.04 LTS, 24.04도 동작)에 처음 한 번 실행: 스왑, Docker, Docker Compose, git, cron 설치
# 사용: bash deploy/ec2-setup.sh   (ubuntu 사용자로 실행, 중간에 sudo 사용)
# 다시 실행해도 이미 된 단계는 건너뛴다.
set -euo pipefail

# apt가 설치 중에 질문 창(서비스 재시작 확인 등)을 띄워 멈추지 않게 하고,
# 처음 부팅 직후 자동 업데이트가 패키지 잠금을 잡고 있으면 끝날 때까지(최대 10분) 기다린다
apt_get() {
  sudo DEBIAN_FRONTEND=noninteractive NEEDRESTART_MODE=a \
    apt-get -y -q -o DPkg::Lock::Timeout=600 "$@"
}

echo "== 0) 첫 부팅 초기화(cloud-init)가 끝나기를 기다림"
cloud-init status --wait >/dev/null 2>&1 || true

# 메모리가 2GB 이하면(t3.small의 실제 값은 약 1.9GB, t3.micro는 1GB) 4GB, 아니면 2GB. 서버 빌드(Gradle)와 실행 중인 API가 겹칠 때 버티게
mem_mb=$(awk '/MemTotal/ {print int($2/1024)}' /proc/meminfo)
if [ "$mem_mb" -lt 3000 ]; then swap_mb=4096; else swap_mb=2048; fi
echo "== 1) 스왑 $((swap_mb / 1024))GB (메모리 ${mem_mb}MB)"
if ! swapon --show | grep -q /swapfile; then
  sudo dd if=/dev/zero of=/swapfile bs=1M count="$swap_mb" status=none
  sudo chmod 600 /swapfile
  sudo mkswap /swapfile >/dev/null
  sudo swapon /swapfile
  grep -q '^/swapfile' /etc/fstab || echo '/swapfile swap swap defaults 0 0' | sudo tee -a /etc/fstab >/dev/null
fi
swapon --show

echo "== 2) Docker, git, cron (Ubuntu 기본 저장소)"
apt_get update
apt_get install docker.io git cron curl ca-certificates
# Compose v2·Buildx 패키지는 Ubuntu 버전에 따라 없거나 오래됐을 수 있다. 있으면 설치하고, 없거나 낮으면 3)·4)에서 GitHub 배포본을 받는다
apt_get install docker-compose-v2 || echo "(docker-compose-v2 패키지 없음 → 3단계에서 설치)"
apt_get install docker-buildx || echo "(docker-buildx 패키지 없음 → 4단계에서 설치)"
sudo systemctl enable --now docker cron
sudo usermod -aG docker "$USER"

# /usr/local/lib에 둔 플러그인이 Ubuntu 패키지(/usr/libexec)보다 먼저 쓰인다
PLUGINS=/usr/local/lib/docker/cli-plugins
sudo mkdir -p "$PLUGINS"

echo "== 3) Docker Compose 플러그인"
if ! sudo docker compose version >/dev/null 2>&1; then
  sudo curl -fsSL -o "$PLUGINS/docker-compose" \
    "https://github.com/docker/compose/releases/latest/download/docker-compose-linux-$(uname -m)"
  sudo chmod +x "$PLUGINS/docker-compose"
fi
sudo docker compose version

echo "== 4) Docker Buildx 0.17 이상 (docker compose build에 필요)"
buildx_ok() {
  local v
  v=$(sudo docker buildx version 2>/dev/null | grep -oE 'v?[0-9]+\.[0-9]+' | head -1 | tr -d v) || return 1
  [ -n "$v" ] && [ "$(printf '%s\n0.17\n' "$v" | sort -V | head -1)" = "0.17" ]
}
if ! buildx_ok; then
  arch=$(uname -m); [ "$arch" = "x86_64" ] && arch=amd64; [ "$arch" = "aarch64" ] && arch=arm64
  tag=$(curl -fsSL https://api.github.com/repos/docker/buildx/releases/latest | grep -m1 '"tag_name"' | cut -d'"' -f4)
  sudo curl -fsSL -o "$PLUGINS/docker-buildx" \
    "https://github.com/docker/buildx/releases/download/${tag}/buildx-${tag}.linux-${arch}"
  sudo chmod +x "$PLUGINS/docker-buildx"
fi
sudo docker buildx version

echo
echo "완료. docker 그룹이 적용되도록 한 번 로그아웃했다가 다시 SSH로 접속하세요 (그 뒤로는 sudo 없이 docker 사용)."
