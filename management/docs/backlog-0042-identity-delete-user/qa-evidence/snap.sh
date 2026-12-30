#!/bin/sh
# snapshot hash of each identity table (excluding nothing), ordered
P=$(dirname $0)/psql.sh
for t in users roles user_roles refresh_tokens user_security_events permissions role_permissions; do
  echo "$t|$($P -c "select count(*), md5(string_agg(x::text, ',' order by x::text)) from identity.$t x")"
done
