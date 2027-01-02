import json,hmac,hashlib,base64,time,uuid,subprocess,os,threading,urllib.request,urllib.error,sys
BASE="http://localhost:18090/api/v1"
SECRET=b"CHANGE_ME_LOCAL_ONLY_dev_signing_key_do_not_use"
os.environ["DOCKER_HOST"]="unix://"+os.path.expanduser("~/.kiri/run/docker.sock")
def b64(b): return base64.urlsafe_b64encode(b).rstrip(b"=").decode()
def tok(sub,roles,perms,exp=900,aud="shopsphere-api",iss="shopsphere",secret=SECRET):
    now=int(time.time())
    h=b64(json.dumps({"alg":"HS256","typ":"JWT"}).encode())
    p=b64(json.dumps({"sub":sub,"iss":iss,"aud":[aud],"iat":now,"exp":now+exp,"jti":str(uuid.uuid4()),"roles":roles,"perms":perms}).encode())
    s=b64(hmac.new(secret,(h+"."+p).encode(),hashlib.sha256).digest())
    return h+"."+p+"."+s
def sql(q):
    r=subprocess.run(["docker","exec","qa0045-pg","psql","-U","shopsphere","-At","-F","|","-c",q],capture_output=True,text=True)
    return (r.stdout+r.stderr).strip()
ADMIN_ID=str(uuid.uuid4()); STAFF_ID=str(uuid.uuid4()); TGT=str(uuid.uuid4())
APERMS=["role:manage","role:read","user:read","user:update","user:delete"]
def mk(u,i,ph):
    sql(f"insert into identity.users(id,username,email,password_hash,full_name,phone) values('{i}','{u}','{u}@example.test','x','{u}','0{ph}')")
sql("delete from identity.users where username like 'qa%'")
mk("qaadmin",ADMIN_ID,"900000001");mk("qastaff",STAFF_ID,"900000002");mk("qatarget",TGT,"900000003")
T_ADMIN=tok(ADMIN_ID,["ADMIN"],APERMS)
T_STAFF=tok(STAFF_ID,["STAFF"],["product:read"])
T_READ=tok(STAFF_ID,["X"],["role:read"])
T_MANAGE_ONLY=tok(STAFF_ID,["X"],["role:manage"])
T_EXP=tok(ADMIN_ID,["ADMIN"],APERMS,exp=-100)
T_BADSIG=tok(ADMIN_ID,["ADMIN"],APERMS,secret=b"x"*40)
cnt=[0]
def cid(): cnt[0]+=1; return "qa45-"+time.strftime("%Y%m%d%H%M%S")+"%03d"%(cnt[0]%1000)
def req(m,path,token=None,body=None,raw=None,headers=None,mid=True):
    h={}
    if token: h["Authorization"]="Bearer "+token
    if mid: h["X-Client-Message-Id"]=cid()
    data=None
    if raw is not None: data=raw if isinstance(raw,bytes) else raw.encode(); h["Content-Type"]="application/json"
    elif body is not None: data=json.dumps(body).encode(); h["Content-Type"]="application/json"
    if headers: h.update(headers)
    r=urllib.request.Request(BASE+path,data=data,method=m,headers=h)
    try:
        resp=urllib.request.urlopen(r,timeout=30); code=resp.status; hd=resp.headers; b=resp.read()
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
    LOG.write(f"  [{tag}] {m} {path} -> {code} Allow={hd.get('Allow')} CC={hd.get('Cache-Control')} body={b[:400].decode(errors='replace')}\n")
def newrole(code=None):
    code=code or ("QA"+uuid.uuid4().hex[:10]).upper()
    r=req("POST","/roles",T_ADMIN,{"code":code,"name":"QA "+code,"description":"desc"})
    assert r[0]==201,r
    return r[2]["data"]["id"],code
def dbrole(i): return sql(f"select name,coalesce(description,'<NULL>'),is_assignable,version,updated_at,is_system,code from identity.roles where id='{i}'")
def events(i): return int(sql(f"select count(*) from identity.user_security_events where event_type='ROLE_UPDATED' and metadata->>'roleId'='{i}'"))
def patch(i,body,tk=None,**kw): 
    tk=T_ADMIN if tk is None else tk
    return req("PATCH","/roles/"+i,tk,body,**kw)
def chk(id,res,code,ecode=None,note=""):
    ok=res[0]==code and (ecode is None or err(res[2])==ecode)
    rec(id,ok,f"expected {code} {ecode or ''}; got {res[0]} {err(res[2])} {note}")
    return ok
print("V:",sql("select version,success from identity.flyway_schema_history order by installed_rank desc limit 3") or sql("select version,success from flyway_schema_history order by installed_rank desc limit 3"))
