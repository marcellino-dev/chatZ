#!/usr/bin/env bash
set -euo pipefail

mkdir -p "$CHTZ_UPLOADS_DIR"
envsubst '${PORT}' \
    < /etc/nginx/templates/default.conf.template \
    > /etc/nginx/conf.d/default.conf

java -jar /app/app.jar &
java_pid=$!
nginx -g 'daemon off;' &
nginx_pid=$!

terminate() {
    kill -TERM "$java_pid" "$nginx_pid" 2>/dev/null || true
    wait "$java_pid" 2>/dev/null || true
    wait "$nginx_pid" 2>/dev/null || true
}

trap terminate TERM INT
set +e
wait -n "$java_pid" "$nginx_pid"
status=$?
set -e
terminate
exit "$status"
