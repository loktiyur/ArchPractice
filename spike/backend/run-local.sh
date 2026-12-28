#!/usr/bin/env bash
# M2.2 spike: build the boot JAR and start it the way the launcher will (§5.6):
# a fresh token, a temp handshake file and this shell's PID as the parent, all through the environment.
# Ctrl-C (or closing the terminal) ends this shell, and the backend exits by itself within ~1 s.
# Extra arguments go to java, e.g.: ./run-local.sh -Xmx256m -XX:+UseSerialGC
set -euo pipefail
cd "$(dirname "$0")/.."

./gradlew -q :backend:bootJar
JAR=backend/build/libs/backend.jar

TMP=$(mktemp -d)
HANDSHAKE="$TMP/handshake"
TOKEN=$(head -c 32 /dev/urandom | base64 | tr '+/' '-_' | tr -d '=')   # 32 bytes, Base64url (43 chars)

ARCHPRACTICE_TOKEN="$TOKEN" \
ARCHPRACTICE_HANDSHAKE_FILE="$HANDSHAKE" \
ARCHPRACTICE_PARENT_PID=$$ \
  java "$@" -jar "$JAR" &
BACKEND=$!

for _ in $(seq 1 240); do
  [[ -f "$HANDSHAKE" ]] && break
  kill -0 "$BACKEND" 2>/dev/null || { echo "backend exited early" >&2; exit 1; }
  sleep 0.25
done
[[ -f "$HANDSHAKE" ]] || { echo "no handshake within 60 s" >&2; kill "$BACKEND"; exit 1; }
PORT=$(cat "$HANDSHAKE")

cat <<MSG

== Backend ready (pid $BACKEND). In another terminal:
export TOKEN='$TOKEN' PORT=$PORT
curl -i -H "Authorization: Bearer \$TOKEN" http://127.0.0.1:\$PORT/actuator/health
curl -N -H "Authorization: Bearer \$TOKEN" -H 'Content-Type: application/json' \\
     -d '{"count":50,"delayMs":100,"idleGapSeconds":0}' http://127.0.0.1:\$PORT/spike/stream
== Ctrl-C here stops it.

MSG
wait "$BACKEND"
