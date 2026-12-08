#!/bin/sh
set -eu

(
  until rabbitmqctl await_startup >/dev/null 2>&1; do
    sleep 1
  done
  rabbitmqctl -q import_definitions /etc/rabbitmq/definitions.json
) &

exec docker-entrypoint.sh rabbitmq-server "$@"
