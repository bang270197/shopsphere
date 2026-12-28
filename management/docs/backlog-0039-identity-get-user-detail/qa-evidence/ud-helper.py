import json,hmac,hashlib,base64,time,uuid,http.client,datetime,subprocess,sys,os
HOST="localhost"; PORT=int(os.environ.get("QA_PORT","18084")); P="/api/v1/users/"
SECRET=os.environ.get("QA_SECRET","<redacted-local-dev-secret>").encode()
def b64(b): return base64.urlsafe_b64encode(b).rstrip(b"=").decode()
def jwt(perms,roles,exp=None,sub=None,secret=SECRET,iss="shopsphere",typ=None):
    e=exp or int(time.time())+900
    c={"sub":sub or str(uuid.uuid4()),"iss":iss,"aud":["shopsphere-api"],"iat":e-900,"exp":e,"roles":roles,"perms":perms}
    if typ: c["typ"]=typ; c["type"]=typ; c["token_type"]=typ
    h=b64(json.dumps({"alg":"HS256","typ":"JWT"}).encode()); p=b64(json.dumps(c).encode())
    return h+"."+p+"."+b64(hmac.new(secret,(h+"."+p).encode(),hashlib.sha256).digest())
ADMIN=jwt(["user:read","user:update"],["ADMIN"]); CUST=jwt(["product:read"],["CUSTOMER"])
EXPIRED=jwt(["user:read"],["ADMIN"],exp=int(time.time())-60)
REFRESHY=jwt(["user:read"],["ADMIN"],typ="refresh")
n=[0]
def cmid():
    n[0]+=1; return "qa39-%s%03d"%(datetime.datetime.utcnow().strftime("%Y%m%d%H%M%S"),n[0]%1000)
def call(path,method="GET",tok=ADMIN,hdr=True,auth=None,extra=None,body=None):
    c=http.client.HTTPConnection(HOST,PORT,timeout=40); h={}
    if hdr: h["X-Client-Message-Id"]=cmid()
    if auth is not None: h["Authorization"]=auth
    elif tok: h["Authorization"]="Bearer "+tok
    h.update(extra or {})
    c.putrequest(method,path,skip_host=False,skip_accept_encoding=True)
    for k,v in h.items(): c.putheader(k,v)
    c.putheader("Content-Length",str(len(body or b""))) if method in("POST","PUT","PATCH") else None
    c.endheaders(body)
    r=c.getresponse(); raw=r.read(); hd={k.lower():v for k,v in r.getheaders()}
    try: j=json.loads(raw)
    except Exception: j=None
    return r.status,hd,j,raw.decode(errors="replace")
def sql(q):
    e=dict(os.environ,DOCKER_HOST="unix://"+os.path.expanduser("~/.kiri/run/docker.sock"))
    return subprocess.run(["docker","exec","qa39-pg","psql","-U","shopsphere","-d","shopsphere","-Atc",q],capture_output=True,text=True,env=e).stdout.strip()
def uid(name): return sql("select id from identity.users where username='%s'"%name)
def err(j): return j["error"]["code"] if j and "error" in j else None
RES=[]
def rec(i,ok,note):
    RES.append((i,ok,note)); print(("PASS " if ok else "FAIL ")+i+" | "+note,flush=True)
def nostore(h): return "no-store" in h.get("cache-control","")
