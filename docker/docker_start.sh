#!/usr/bin/env bash
set -e

docker_dir=$(cd -- "$(dirname -- "$0")" && pwd)
exec docker compose --env-file "$docker_dir/.env" -f "$docker_dir/docker-compose.yml" up "$@"
