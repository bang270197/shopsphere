# thư viện kiểm thử (scratchpad, không nằm trong repo)
S=<scratch>
BASE=${BASE:-http://127.0.0.1:8081}
cmid() { perl -MTime::HiRes=gettimeofday -MPOSIX -e '($s,$us)=gettimeofday; @t=gmtime($s); printf("anonymous-%04d%02d%02d%02d%02d%02d%03d",$t[5]+1900,$t[4]+1,$t[3],$t[2],$t[1],$t[0],$us/1000)'; }
sql() { docker exec qa-pg-0031 psql -U qauser shopsphere -At -c "$1"; }
# register u e pw
reg() { curl -sS -o /dev/null -w '%{http_code}' -X POST $BASE/api/v1/auth/register -H 'Content-Type: application/json' -H "X-Client-Message-Id: $(cmid)" -d "{\"username\":\"$1\",\"email\":\"$2\",\"password\":\"$3\",\"confirmPassword\":\"$3\",\"fullName\":\"Nguyen Van A\",\"phone\":\"09$(printf %08d $((RANDOM*RANDOM%100000000)))\"}"; }
# L identifier password : in toàn bộ response (đầu + thân) ra stdout
L() { jq -nc --arg i "$1" --arg p "$2" '{identifier:$i,password:$p}' | curl -sS -i -X POST $BASE/api/v1/auth/login -H 'Content-Type: application/json' -H "X-Client-Message-Id: $(cmid)" --data-binary @- ; }
# Lraw 'jsonbody' [curl args]
Lraw() { b="$1"; shift; printf '%s' "$b" | curl -sS -i -X POST $BASE/api/v1/auth/login -H 'Content-Type: application/json' -H "X-Client-Message-Id: $(cmid)" --data-binary @- "$@"; }
code() { head -1 | awk '{print $2}'; }
body() { sed -e '1,/^\r\{0,1\}$/d'; }
errcode() { body | jq -r '.error.code // "-"'; }
uid() { sql "select id from identity.users where lower(username)=lower('$1')"; }
st() { sql "select status||'|'||failed_login_attempts||'|'||coalesce(locked_until::text,'null') from identity.users where lower(username)=lower('$1')"; }
ev() { sql "select event_type||':'||result from identity.user_security_events where user_id=(select id from identity.users where lower(username)=lower('$1')) order by created_at,id" | tr '\n' ' '; }
evc() { sql "select event_type, count(*) from identity.user_security_events where user_id=(select id from identity.users where lower(username)=lower('$1')) group by 1 order by 1" | tr '\n' ' '; }
rtc() { sql "select count(*) from identity.refresh_tokens where user_id=(select id from identity.users where lower(username)=lower('$1'))"; }
