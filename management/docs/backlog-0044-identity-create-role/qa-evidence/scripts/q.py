import base64,json,hmac,hashlib,base64,time,uuid,http.client,datetime,subprocess,sys,os,threading,secrets,re
HOST="localhost"; PORT=int(os.environ.get("QA_PORT","18110")); P="/api/v1/roles"
SECRET=os.environ.get("QA_SECRET") and os.environ["QA_SECRET"].encode() or open(os.path.join(os.path.dirname(os.path.abspath(__file__)),"..","secret.txt")).read().strip().encode()  # local dev key; written as <redacted-local-dev-secret> in evidence
def b64(b): return base64.urlsafe_b64encode(b).rstrip(b"=").decode()
def jwt(perms,roles,exp=None,sub=None,secret=SECRET,iss="shopsphere",typ=None):
    e=exp or int(time.time())+900
    c={"sub":sub or str(uuid.uuid4()),"iss":iss,"aud":["shopsphere-api"],"iat":e-900,"exp":e,"roles":roles,"perms":perms}
    if typ: c["typ"]=typ
    h=b64(json.dumps({"alg":"HS256","typ":"JWT"}).encode()); p=b64(json.dumps(c).encode())
    return h+"."+p+"."+b64(hmac.new(secret,(h+"."+p).encode(),hashlib.sha256).digest())
ADMIN_PERMS=["inventory:manage","order:create","order:manage","order:read","order:read_own","order:update","permission:manage","product:manage","product:read","role:manage","role:read","user:delete","user:read","user:update"]
PRE_V6_ADMIN=[p for p in ADMIN_PERMS if p!="role:read"]
ADMIN=jwt(ADMIN_PERMS,["ADMIN","CUSTOMER"]); 
STAFF=jwt(["order:read","order:update","product:read"],["STAFF"])
CUST=jwt(["order:create","order:read_own","product:read"],["CUSTOMER"])
OLDADMIN=jwt(PRE_V6_ADMIN,["ADMIN"])
ONLYREAD=jwt(["role:read"],["CUSTOMER"])   # role:read but not ADMIN role
MANAGEONLY=jwt(["role:manage"],["ADMIN"])
EXPIRED=jwt(ADMIN_PERMS,["ADMIN"],exp=int(time.time())-60)
lk=threading.Lock()
def cmid(): return "qa44-"+datetime.datetime.utcnow().strftime("%Y%m%d%H%M%S%f")[:17]
def call(path=P,method="GET",tok=ADMIN,hdr=True,auth=None,extra=None,body=None,ctype=None,port=None):
    if isinstance(body,(dict,list)): body=json.dumps(body).encode(); ctype=ctype or "application/json"
    if isinstance(body,str): body=body.encode()
    c=http.client.HTTPConnection(HOST,port or PORT,timeout=60); h={}
    if hdr is True: h["X-Client-Message-Id"]=cmid()
    elif isinstance(hdr,str): h["X-Client-Message-Id"]=hdr
    if auth is not None: h["Authorization"]=auth
    elif tok: h["Authorization"]="Bearer "+tok
    if ctype: h["Content-Type"]=ctype
    h.update(extra or {})
    c.putrequest(method,path,skip_accept_encoding=True)
    for k,v in h.items(): c.putheader(k,v)
    if body is not None: c.putheader("Content-Length",str(len(body)))
    c.endheaders(body)
    r=c.getresponse(); raw=r.read(); hd={k.lower():v for k,v in r.getheaders()}
    try: j=json.loads(raw)
    except Exception: j=None
    s=raw.decode(errors="replace")
    lf=os.environ.get("QA_LOG")
    if lf:
        t=re.sub(r"eyJ[\w\-\.]+","<redacted-token>",s)
        with lk: open(lf,"a").write("%s %s [%s] -> %s | Allow=%s CC=%s | %s\n"%(method,path[:90],"auth" if tok or auth else "noauth",r.status,hd.get("allow"),hd.get("cache-control"),t[:500].replace("\n"," ")))
    return r.status,hd,j,s
def sql(q,pgc=None):
    e=dict(os.environ,DOCKER_HOST="unix://"+os.path.expanduser("~/.kiri/run/docker.sock"))
    r=subprocess.run(["docker","exec","-i",pgc or os.environ.get("QA_PGC","qa44-pg"),"psql","-U","shopsphere","-d","shopsphere","-At","-v","ON_ERROR_STOP=1"],input=q,capture_output=True,text=True,env=e)
    if r.returncode: raise RuntimeError(r.stderr)
    return r.stdout.strip()
def err(j): return j["error"]["code"] if j and isinstance(j.get("error"),dict) else None
RES=[]
def rec(i,ok,note):
    RES.append((i,ok,note)); print(("PASS " if ok else "FAIL ")+i+" | "+note,flush=True)
def nostore(h): return "no-store" in h.get("cache-control","")
K8={"id","code","name","description","isSystem","isAssignable","createdAt","updatedAt"}
ISO=re.compile(r"^\d{4}-\d\d-\d\dT\d\d:\d\d:\d\d(\.\d{1,9})?Z$")
def d(r): return (r[0],err(r[2]))
