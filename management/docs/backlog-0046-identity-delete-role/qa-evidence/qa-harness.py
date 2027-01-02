import json,hmac,hashlib,base64,time,uuid,subprocess,os,threading,urllib.request,urllib.error,sys,socket
BASE="http://localhost:18091/api/v1"
SECRET=b"CHANGE_ME_LOCAL_ONLY_dev_signing_key_do_not_use"
os.environ["DOCKER_HOST"]="unix://"+os.path.expanduser("~/.kiri/run/docker.sock")
def b64(b): return base64.urlsafe_b64encode(b).rstrip(b"=").decode()
def tok(sub,roles,perms,exp=900,aud="shopsphere-api",iss="shopsphere",secret=SECRET):
    now=int(time.time())
    h=b64(json.dumps({"alg":"HS256","typ":"JWT"}).encode())
    p=b64(json.dumps({"sub":sub,"iss":iss,"aud":[aud],"iat":now-1000 if exp<0 else now,"exp":now+exp,"jti":str(uuid.uuid4()),"roles":roles,"perms":perms}).encode())
    s=b64(hmac.new(secret,(h+"."+p).encode(),hashlib.sha256).digest())
    return h+"."+p+"."+s
def sql(q,stdin=False):
    a=["docker","exec"]+(["-i"] if stdin else [])+["qa0046-pg","psql","-U","shopsphere","-At","-F","|"]
    r=subprocess.run(a+(["-f","-"] if stdin else ["-c",q]),input=q if stdin else None,capture_output=True,text=True)
    return (r.stdout+r.stderr).strip()
ADMIN_ID=str(uuid.uuid4()); STAFF_ID=str(uuid.uuid4())
APERMS=["role:manage","role:read","user:read","user:update","user:delete"]
def mkuser(tag,status="ACTIVE",deleted=False,i=None):
    i=i or str(uuid.uuid4()); n=(tag+uuid.uuid4().hex[:6])
    ph="0"+str(uuid.uuid4().int)[:9]
    sql(f"insert into identity.users(id,username,email,password_hash,full_name,phone,status,deleted_at) values('{i}','{n}','{n}@example.test','x','{n}','{ph}','{status}',{'now()' if deleted else 'null'})")
    return i
sql("delete from identity.users where username like 'qaadmin%'")
mkuser("qaadmin",i=ADMIN_ID)
T_ADMIN=tok(ADMIN_ID,["ADMIN"],APERMS)
T_STAFF=tok(STAFF_ID,["STAFF"],["product:read"])
T_READ=tok(STAFF_ID,["X"],["role:read"])
T_EXP=tok(ADMIN_ID,["ADMIN"],APERMS,exp=-100)
T_BADSIG=tok(ADMIN_ID,["ADMIN"],APERMS,secret=b"x"*40)
cnt=[0]
def cid(): cnt[0]+=1; return "qa46-"+time.strftime("%Y%m%d%H%M%S")+"%03d"%(cnt[0]%1000)
def req(m,path,token=None,body=None,raw=None,headers=None,mid=True,timeout=30):
    h={}
    if token: h["Authorization"]="Bearer "+token
    if mid: h["X-Client-Message-Id"]=cid()
    data=None
    if raw is not None: data=raw if isinstance(raw,bytes) else raw.encode(); h["Content-Type"]="application/json"
    elif body is not None: data=json.dumps(body).encode(); h["Content-Type"]="application/json"
    if headers: h.update(headers)
    r=urllib.request.Request(BASE+path,data=data,method=m,headers=h)
    try:
        resp=urllib.request.urlopen(r,timeout=timeout); code=resp.status; hd=resp.headers; b=resp.read()
    except urllib.error.HTTPError as e:
        code=e.code; hd=e.headers; b=e.read()
    try: j=json.loads(b)
    except Exception: j=None
    return code,hd,j,b
def err(j):
    if not j: return None
    e=j.get("error") or j
    return e.get("code") if isinstance(e,dict) else None
R=[]; LOG=open(os.environ["EVID"],"w")
def rec(id,ok,note):
    R.append((id,ok,note)); print(("PASS " if ok else "FAIL ")+id+" "+note); LOG.write(("PASS " if ok else "FAIL ")+id+" "+note+"\n"); LOG.flush()
def logreq(tag,m,path,res):
    code,hd,j,b=res
    LOG.write(f"  [{tag}] {m} {path} -> {code} Allow={hd.get('Allow')} CC={hd.get('Cache-Control')} body={b[:400].decode(errors='replace')}\n"); LOG.flush()
def newrole(perms=2,code=None):
    code=code or ("QA"+uuid.uuid4().hex[:10]).upper()
    r=req("POST","/roles",T_ADMIN,{"code":code,"name":"QA "+code,"description":"desc"})
    assert r[0]==201,r
    i=r[2]["data"]["id"]
    if perms:
        sql(f"insert into identity.role_permissions(role_id,permission_id) select '{i}',id from identity.permissions order by code limit {perms}")
    return i,code
def dbrole(i): return sql(f"select deleted_at is not null,version,updated_at,deleted_at from identity.roles where id='{i}'")
def ev(i=None): 
    w=f" and metadata->>'roleId'='{i}'" if i else ""
    return int(sql(f"select count(*) from identity.user_security_events where event_type='ROLE_DELETED'{w}"))
def rp(i): return sql(f"select string_agg(permission_id::text||':'||coalesce(deleted_at::text,'N'),',' order by permission_id) from identity.role_permissions where role_id='{i}'")
def ur(i): return sql(f"select string_agg(id::text||':'||user_id::text||':'||coalesce(deleted_at::text,'N'),',' order by id) from identity.user_roles where role_id='{i}'")
def assign(i,u,deleted=False): sql(f"insert into identity.user_roles(user_id,role_id,deleted_at) values('{u}','{i}',{'now()' if deleted else 'null'})")
def dele(i,tk=None,**kw):
    tk=T_ADMIN if tk is None else tk
    return req("DELETE","/roles/"+i,tk,**kw)
def chk(id,res,code,ecode=None,note=""):
    ok=res[0]==code and (ecode is None or err(res[2])==ecode)
    rec(id,ok,f"expected {code} {ecode or ''}; got {res[0]} {err(res[2])} {note}")
    return ok
