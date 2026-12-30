#!/bin/sh
export DOCKER_HOST=unix://$HOME/.kiri/run/docker.sock
exec docker exec -i ${PGC:-qa43-pg} psql -U shopsphere -d shopsphere -At "$@"
