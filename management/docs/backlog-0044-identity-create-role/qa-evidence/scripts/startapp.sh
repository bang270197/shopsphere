#!/bin/sh
cd /private/tmp/claude-502/-Users-nguyenngocbang-Main-vibecode-shopsphere-management/4c681eef-59d7-4a13-8a9c-76e34272312d/scratchpad/qa44
SPRING_PROFILES_ACTIVE=dev POSTGRES_PORT=${PGPORT:-55460} POSTGRES_DB=shopsphere JWT_SECRET=$(cat /private/tmp/claude-502/-Users-nguyenngocbang-Main-vibecode-shopsphere-management/4c681eef-59d7-4a13-8a9c-76e34272312d/scratchpad/qa44/secret.txt) SERVER_PORT=${SPORT:-18110} nohup java -jar ${JAR:-jb/target/shopsphere-backend-0.0.1-SNAPSHOT.jar} > ev/${1:-app.log} 2>&1 &
echo $! > ${2:-app.pid}
