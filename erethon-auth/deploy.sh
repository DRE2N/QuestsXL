#!/bin/bash
set -euo pipefail
cd "$(dirname "$0")"
kubectl -n erethon create configmap erethon-auth --from-file=server.ts --from-file=../hermes/web/password.ts --dry-run=client -o yaml | kubectl -n erethon apply -f -
kubectl -n erethon apply -f deploy.yaml -f player-auth.yaml -f docs-redirect.yaml
kubectl -n erethon rollout restart deployment/erethon-auth
kubectl -n erethon rollout status deployment/erethon-auth --timeout=90s
