#!/bin/sh
export DOCKER_HOST=unix://$HOME/.kiri/run/docker.sock
export TESTCONTAINERS_RYUK_DISABLED=true
cd /private/tmp/claude-502/-Users-nguyenngocbang-Main-vibecode-shopsphere-management/4c681eef-59d7-4a13-8a9c-76e34272312d/scratchpad/qa44/clean
for i in 1 2 3; do
  sh ./mvnw -B clean verify > /private/tmp/claude-502/-Users-nguyenngocbang-Main-vibecode-shopsphere-management/4c681eef-59d7-4a13-8a9c-76e34272312d/scratchpad/qa44/ev/verify-run$i.log 2>&1
  echo "run $i exit $?" >> /private/tmp/claude-502/-Users-nguyenngocbang-Main-vibecode-shopsphere-management/4c681eef-59d7-4a13-8a9c-76e34272312d/scratchpad/qa44/ev/verify-status.txt
done
echo done >> /private/tmp/claude-502/-Users-nguyenngocbang-Main-vibecode-shopsphere-management/4c681eef-59d7-4a13-8a9c-76e34272312d/scratchpad/qa44/ev/verify-status.txt
