#!/bin/bash
# Deploy the PhoneLock hub (server/) to the "apps" host, the same way other projects there deploy:
# a git checkout under /home/apps, docker compose on the shared nginx network, and a site file in nginx.
#   scripts/deploy/deploy-hub.sh            # deploys origin/main
# Needs on the host, once: /home/apps/phonelock/server/.env (from .env.example) and, for push,
# server/secrets/firebase.json. Both are git-ignored and survive the reset below.
# The shared nginx's sites folder belongs to the same account, so no root is needed;
# DEPLOY_NGINX_SITES_DIR overrides where it is, as in devkit's deploy.
set -euo pipefail
cd "$(dirname "$0")/../.."
HOST=${DEPLOY_SSH_HOST:-apps}
DIR=${DEPLOY_REPO_PATH:-/home/apps/phonelock}
SITES=${DEPLOY_NGINX_SITES_DIR:-/home/apps/nginx/conf.d}
REPO=https://github.com/Dynamic-Solutions-Canada/phonelock.git

# Only deploy what is pushed, so the host matches the repo.
git fetch -q origin main
[ -z "$(git status --porcelain -- server)" ] || { echo "server/ has uncommitted changes"; exit 1; }
[ "$(git rev-parse HEAD)" = "$(git rev-parse origin/main)" ] || { echo "HEAD is not origin/main; push first"; exit 1; }

# The remote script runs under 'bash -s' with errexit, one command per line, so any failure stops it.
ssh "$HOST" "bash -s -- '$DIR' '$REPO' '$SITES'" <<'REMOTE'
set -euo pipefail
DIR=$1
REPO=$2
SITES=$3
if [ ! -d "$DIR/.git" ]; then
  git clone -q "$REPO" "$DIR"
fi
cd "$DIR"
git fetch -q origin main
old_yml=$(sha256sum server/server.yml | cut -c1-64)
git reset -q --hard origin/main
cd server
if [ ! -f .env ]; then
  echo "create $DIR/server/.env from .env.example first"
  exit 1
fi
mkdir -p -m 700 secrets
chmod 700 secrets
domain=$(sed -n 's/^PHONELOCK_DOMAIN=//p' .env)
if [ -z "$domain" ]; then
  echo "PHONELOCK_DOMAIN is empty in .env"
  exit 1
fi

docker compose -f compose.server.yml up -d
# ntfy reads server.yml only at start, and a changed bind-mounted file doesn't recreate the container.
if [ "$old_yml" != "$(sha256sum server.yml | cut -c1-64)" ]; then
  docker compose -f compose.server.yml restart hub
fi

# The shared nginx reads sites from $SITES (read-only inside the container); install only when
# changed. The previous files are kept in site-backups/ beside it (outside conf.d, CTR-8), and put
# back if the new config doesn't pass nginx -t.
site=$(mktemp)
sed "s/__DOMAIN__/$domain/" nginx.conf > "$site"
if ! cmp -s "$site" "$SITES/phonelock.conf" || ! cmp -s nginx.proxy "$SITES/phonelock.proxy"; then
  backups="$(dirname "$SITES")/site-backups"
  stamp=$(date -u +%Y%m%dT%H%M%SZ)
  mkdir -p "$backups"
  for name in phonelock.conf phonelock.proxy; do
    if [ -f "$SITES/$name" ]; then
      cp -p "$SITES/$name" "$backups/$name.$stamp"
    fi
  done
  install -m 644 nginx.proxy "$SITES/phonelock.proxy"
  install -m 644 "$site" "$SITES/phonelock.conf"
  if ! docker exec nginx nginx -t; then
    echo "new nginx config failed its test; restoring the previous one"
    for name in phonelock.conf phonelock.proxy; do
      if [ -f "$backups/$name.$stamp" ]; then
        cp -p "$backups/$name.$stamp" "$SITES/$name"
      else
        rm -f "$SITES/$name"
      fi
    done
    exit 1
  fi
  docker exec nginx nginx -s reload
fi
rm -f "$site"

sleep 3
docker exec phonelock-hub wget -q -O - http://localhost:80/v1/health
REMOTE
