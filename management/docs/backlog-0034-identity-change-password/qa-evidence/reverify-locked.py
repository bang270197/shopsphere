import http.client, json, subprocess, time, os, sys
os.environ["DOCKER_HOST"]="unix:///Users/nguyenngocbang/.kiri/run/docker.sock"
P=18096; out=[]
def log(s): print(s); out.append(s)
def call(m,path,body=None,tok=None):
    h={"X-Client-Message-Id":"qa34c-"+time.strftime("%Y%m%d%H%M%S")+"%03d"%(time.time()*1000%1000)}
    if tok: h["Authorization"]="Bearer "+tok
    if body is not None: h["Content-Type"]="application/json"
    c=http.client.HTTPConnection("127.0.0.1",P,timeout=30)
    c.request(m,path,json.dumps(body) if body is not None else None,h)
    r=c.getresponse(); b=r.read(); c.close()
    try: j=json.loads(b)
    except: j=None
    return r.status,j
def sql(q):
    return subprocess.run(["docker","exec","qa34c-pg","psql","-U","shop","-d","shop","-At","-F","|","-c",q],capture_output=True,text=True).stdout.strip()
def snap(u): return sql("select status,failed_login_attempts,locked_until is not null,md5(password_hash),password_changed_at,updated_at from identity.users where username='%s'"%u)+" | tokens_revoked/total="+sql("select count(*) filter (where revoked_at is not null)||'/'||count(*) from identity.refresh_tokens where user_id=(select id from identity.users where username='%s')"%u)+" | events="+sql("select count(*) from identity.user_security_events where user_id=(select id from identity.users where username='%s')"%u)
PW="StrongPass123"; u="qalock%d"%(time.time()%100000)
st,j=call("POST","/api/v1/auth/register",{"username":u,"email":u+"@example.test","password":PW,"confirmPassword":PW,"fullName":"QA","phone":"09%08d"%(time.time()%1e8)}); log("register %s"%st)
toks=[]
for i in range(2):
    st,j=call("POST","/api/v1/auth/login",{"identifier":u,"password":PW}); log("login %s"%st); toks.append(j["data"]["accessToken"] if j and "data" in j else j)
tok=toks[0] if isinstance(toks[0],str) else None
if not tok: log(str(j)); sys.exit()
log("before lock: "+snap(u))
st,j=call("GET","/api/v1/auth/me",tok=tok); log("/me before lock -> %s"%st)
for i in range(5):
    st,j=call("POST","/api/v1/auth/login",{"identifier":u,"password":"Wrong%dpass"%i}); log("wrong login %d -> %s %s"%(i+1,st,(j or {}).get("error",{}).get("code")))
st,j=call("POST","/api/v1/auth/login",{"identifier":u,"password":PW}); log("right pw while locked -> %s %s"%(st,(j or {}).get("error",{}).get("code")))
s0=snap(u); log("after lock: "+s0)
st,j=call("GET","/api/v1/auth/me",tok=tok); log("/me locked -> %s %s"%(st,(j or {}).get("error",{}).get("code")))
for body in ({"currentPassword":PW,"newPassword":"NewStrong456","confirmNewPassword":"NewStrong456"},{"currentPassword":"bad","newPassword":"NewStrong456","confirmNewPassword":"NewStrong456"}):
    st,j=call("POST","/api/v1/auth/change-password",body,tok=tok); log("change-password locked -> %s %s"%(st,(j or {}).get("error",{}).get("code")))
s1=snap(u); log("after attempts: "+s1); log("DB UNCHANGED: %s"%(s0==s1))
st,j=call("POST","/api/v1/auth/logout",tok=tok); log("logout locked -> %s %s"%(st,json.dumps(j)[:200]))
log("after logout: "+snap(u))
open(sys.argv[1],"w").write("\n".join(out)+"\n")
