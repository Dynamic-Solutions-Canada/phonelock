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

# The shared nginx reads sites from $SITES (read-only inside the container). devkit's installer
# (CTR-8) installs the site and its proxy include as one set when changed, keeps the previous
# files in site-backups/ beside it, and puts them back if nginx -t fails.
site=$(mktemp)
sed "s/__DOMAIN__/$domain/" nginx.conf > "$site"
install_status=0
bash ../scripts/deploy/install-site-files.sh --dir "$SITES" --backups "$(dirname "$SITES")/site-backups" \
  --file "$site" phonelock.conf --file nginx.proxy phonelock.proxy || install_status=$?
rm -f "$site"
[ "$install_status" -eq 0 ] || exit "$install_status"

sleep 3
docker exec phonelock-hub wget -q -O - http://localhost:80/v1/health
REMOTE
