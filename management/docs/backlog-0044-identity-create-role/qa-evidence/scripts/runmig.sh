#!/bin/sh
# usage: runmig.sh PGPORT SPORT [target]  -> start app, wait, stop; echo up/down
SP=$(cd $(dirname $0); pwd)
export SPRING_PROFILES_ACTIVE=dev POSTGRES_PORT=$1 POSTGRES_DB=shopsphere JWT_SECRET=$(cat $SP/secret.txt) SERVER_PORT=$2
[ -n "$3" ] && export SPRING_FLYWAY_TARGET=$3
java -jar $SP/jb/target/shopsphere-backend-0.0.1-SNAPSHOT.jar > $SP/ev/${4:-mig.log} 2>&1 &
PID=$!
up=no
for i in $(seq 1 40); do sleep 2; kill -0 $PID 2>/dev/null || break; curl -s -o /dev/null -m 2 localhost:$2/actuator/health && { up=yes; break; }; done
kill $PID 2>/dev/null; wait $PID 2>/dev/null
echo up=$up
