import json,hmac,hashlib,base64,time,uuid,http.client,datetime,subprocess,sys,os,threading,secrets
HOST="localhost"; PORT=int(os.environ.get("QA_PORT","18092")); P="/api/v1/users/"
SECRET=os.environ.get("QA_SECRET","<redacted-local-dev-secret>").encode()  # dev key, written as <redacted-local-dev-secret> in the report
def b64(b): return base64.urlsafe_b64encode(b).rstrip(b"=").decode()
def jwt(perms,roles,exp=None,sub=None,secret=SECRET,iss="shopsphere",typ=None):
    e=exp or int(time.time())+900
    c={"sub":sub or str(uuid.uuid4()),"iss":iss,"aud":["shopsphere-api"],"iat":e-900,"exp":e,"roles":roles,"perms":perms}
    if typ: c["typ"]=typ; c["type"]=typ; c["token_type"]=typ
    h=b64(json.dumps({"alg":"HS256","typ":"JWT"}).encode()); p=b64(json.dumps(c).encode())
    return h+"."+p+"."+b64(hmac.new(secret,(h+"."+p).encode(),hashlib.sha256).digest())
def admin(sub=None): return jwt(["user:read","user:update","user:delete"],["ADMIN"],sub=sub)
ADMIN=admin(); CUST=jwt(["product:read"],["CUSTOMER"]); READONLY=jwt(["user:read"],["ADMIN"]); UPDONLY=jwt(["user:update"],["STAFF"])
EXPIRED=jwt(["user:read","user:update"],["ADMIN"],exp=int(time.time())-60)
n=[0]; lk=threading.Lock()
def cmid():
    with lk: n[0]+=1; k=n[0]
    return "qa42-%s"%(datetime.datetime.utcnow().strftime("%Y%m%d%H%M%S%f")[:17])
def call(path,method="PATCH",tok=ADMIN,hdr=True,auth=None,extra=None,body=None,ctype="application/json"):
    if isinstance(body,(dict,list)): body=json.dumps(body).encode()
    if isinstance(body,str): body=body.encode()
    c=http.client.HTTPConnection(HOST,PORT,timeout=60); h={}
    if hdr: h["X-Client-Message-Id"]=cmid()
    if auth is not None: h["Authorization"]=auth
    elif tok: h["Authorization"]="Bearer "+tok
    if ctype and (method in("POST","PUT","PATCH") or body is not None): h["Content-Type"]=ctype
    h.update(extra or {})
    c.putrequest(method,path,skip_accept_encoding=True)
    for k,v in h.items(): c.putheader(k,v)
    if method in("POST","PUT","PATCH") or body is not None: c.putheader("Content-Length",str(len(body or b"")))
    c.endheaders(body)
    r=c.getresponse(); raw=r.read(); hd={k.lower():v for k,v in r.getheaders()}
    try: j=json.loads(raw)
    except Exception: j=None
    body_s=raw.decode(errors="replace")
    lf=os.environ.get("QA_LOG")
    if lf:
        with lk: open(lf,"a").write("%s %s -> %s %s\n"%(method,path[:90],r.status,body_s[:600].replace("\n"," ")))
    return r.status,hd,j,body_s
def delete(uid,body=None,tok=None,**kw): return call(P+str(uid),"DELETE",**({"tok":tok} if tok is not None else {}),**({"body":body} if body is not None else {}),**kw)
def patch(uid,body,tok=ADMIN,**kw): return call(P+str(uid),"PATCH",tok=tok,body=body,**kw)
def sql(q):
    e=dict(os.environ,DOCKER_HOST="unix://"+os.path.expanduser("~/.kiri/run/docker.sock"))
    r=subprocess.run(["docker","exec","-i",os.environ.get("QA_PGC","qa42-pg"),"psql","-U","shopsphere","-d","shopsphere","-At","-v","ON_ERROR_STOP=1"],input=q,capture_output=True,text=True,env=e)
    if r.returncode: raise RuntimeError(r.stderr)
    return r.stdout.strip()
HASH='$2a$10$FAKEHASHFAKEHASHFAKEHASHFAKEHASHFAKEHASHFAKEHASHFAKEHAS'
def mk(username,email=None,status="ACTIVE",roles=("CUSTOMER",),failed=0,locked_until=None,deleted=False,tokens=0):
    email=email or username.lower()+"@qa42.test"
    lu="'%s'"%locked_until if locked_until else "NULL"
    q="INSERT INTO identity.users(username,email,password_hash,full_name,phone,status,failed_login_attempts,locked_until,updated_at) VALUES('%s','%s','%s','Fake','0900000000','%s',%d,%s,'2026-12-20T10:00:00Z') RETURNING id"%(username,email,HASH,status,failed,lu)
    u=sql(q).split("\n")[0]
    for r in roles: sql("INSERT INTO identity.user_roles(user_id,role_id) SELECT '%s',id FROM identity.roles WHERE code='%s' AND deleted_at IS NULL"%(u,r))
    if deleted: sql("UPDATE identity.users SET deleted_at=now() WHERE id='%s'"%u)
    for i in range(tokens): add_token(u)
    return u
def add_token(u):
    t=secrets.token_urlsafe(32)[:43]
    sql("INSERT INTO identity.refresh_tokens(user_id,family_id,token_hash,expires_at) VALUES('%s',gen_random_uuid(),'%s',now()+interval '7 days')"%(u,hashlib.sha256(t.encode()).hexdigest()))
    return t
def active_tokens(u): return int(sql("select count(*) from identity.refresh_tokens where user_id='%s' and revoked_at is null"%u))
def row(u): return sql("select username||'|'||email||'|'||status||'|'||failed_login_attempts||'|'||coalesce(locked_until::text,'NULL')||'|'||updated_at::text from identity.users where id='%s'"%u)
def events(u): return [tuple(x.split("|",2)) for x in sql("select event_type||'|'||coalesce(actor_user_id::text,'')||'|'||metadata::text from identity.user_security_events where user_id='%s' order by created_at,id"%u).split("\n") if x]
def nev(u): return int(sql("select count(*) from identity.user_security_events where user_id='%s'"%u))
def active_admins(): return int(sql("select count(*) from identity.users u where status='ACTIVE' and deleted_at is null and exists(select 1 from identity.user_roles ur join identity.roles r on r.id=ur.role_id where ur.user_id=u.id and ur.deleted_at is null and r.code='ADMIN' and r.deleted_at is null)"))
def neutralize_admins(keep=()):
    k=",".join("'%s'"%x for x in keep) or "'00000000-0000-0000-0000-000000000000'"
    sql("update identity.users set status='DISABLED' where id not in (%s) and id in (select user_id from identity.user_roles ur join identity.roles r on r.id=ur.role_id where r.code='ADMIN')"%k)
def err(j): return j["error"]["code"] if j and isinstance(j.get("error"),dict) else None
RES=[]
def rec(i,ok,note):
    RES.append((i,ok,note)); print(("PASS " if ok else "FAIL ")+i+" | "+note,flush=True)
def nostore(h): return "no-store" in h.get("cache-control","")
_c=[0]
def uname(p="qa"): _c[0]+=1; return "%s_%s%d"%(p,secrets.token_hex(3),_c[0])
def tokrows(u): return sql("select count(*) filter (where revoked_at is null), count(*) filter (where revoked_at is not null), count(*) from identity.refresh_tokens where user_id='%s'"%u)
def add_token_ex(u,family=None,revoked=False,expired=False):
    t=secrets.token_urlsafe(32)[:43]; fam="'%s'"%family if family else "gen_random_uuid()"
    ca="now()-interval '2 days'" if expired else "now()"
    ea="now()-interval '1 day'" if expired else "now()+interval '7 days'"
    sql("INSERT INTO identity.refresh_tokens(user_id,family_id,token_hash,expires_at,created_at,revoked_at) VALUES('%s',%s,'%s',%s,%s,%s)"%(u,fam,hashlib.sha256(t.encode()).hexdigest(),ea,ca,"now()-interval '1 hour'" if revoked else "NULL"))
    return t
from collections import Counter
def par(jobs):
    b=threading.Barrier(len(jobs)); res=[None]*len(jobs)
    def w(i,f):
        b.wait(); res[i]=f()
    th=[threading.Thread(target=w,args=(i,f)) for i,f in enumerate(jobs)]
    [t.start() for t in th]; [t.join() for t in th]; return res
def sig(r): return (r[0],err(r[2]))
