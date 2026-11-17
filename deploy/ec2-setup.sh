#!/usr/bin/env bash
# EC2(Amazon Linux 2023)에 처음 한 번 실행: 스왑 2GB, Docker, Docker Compose, git, cron 설치
# 사용: bash deploy/ec2-setup.sh   (ec2-user로 실행, 중간에 sudo 사용)
# 다시 실행해도 이미 된 단계는 건너뛴다.
set -euo pipefail

echo "== 1) 스왑 2GB (메모리 4GB에 서버 빌드·API·워커가 같이 돌아서)"
if ! swapon --show | grep -q /swapfile; then
  sudo dd if=/dev/zero of=/swapfile bs=1M count=2048 status=none
  sudo chmod 600 /swapfile
  sudo mkswap /swapfile >/dev/null
  sudo swapon /swapfile
  grep -q '^/swapfile' /etc/fstab || echo '/swapfile swap swap defaults 0 0' | sudo tee -a /etc/fstab >/dev/null
fi
swapon --show

echo "== 2) Docker, git, cron"
sudo dnf install -y -q docker git cronie
sudo systemctl enable --now docker crond
sudo usermod -aG docker ec2-user

PLUGINS=/usr/local/lib/docker/cli-plugins
sudo mkdir -p "$PLUGINS"

echo "== 3) Docker Compose 플러그인 (Amazon Linux 저장소에 없어서 GitHub 배포본을 받는다)"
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
