#!/usr/bin/env bash
docker_dir=`dirname $0`
sudo docker-compose --env-file $docker_dir/.env -f $docker_dir/docker-compose.yml up