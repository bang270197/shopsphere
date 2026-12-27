import http.client, json, subprocess, time, uuid, hmac, hashlib, base64, os, random, itertools
PORT=int(os.environ.get("QPORT","18094"))
CT="qa34-pg"
_c=itertools.count()
TR=[]
def flush(name):
    open(os.path.join(os.path.dirname(__file__),'..','ev',name),'w').write('\n'.join(TR)+'\n'); TR.clear()
def mid(prefix="qa34"):
    t=time.gmtime(); ms=int((time.time()%1)*1000)
    return "%s-%s%03d"%(prefix,time.strftime("%Y%m%d%H%M%S",t),ms)
def call(method,path,body=None,token=None,headers=None,raw=None,msgid=True,ctype="application/json"):
    h={}
    if msgid is True: h["X-Client-Message-Id"]=mid()
    elif msgid: h["X-Client-Message-Id"]=msgid
    if token is not None: h["Authorization"]="Bearer "+token
    if body is not None or raw is not None: h["Content-Type"]=ctype
    if headers: h.update(headers)
    data = raw if raw is not None else (json.dumps(body,ensure_ascii=False) if body is not None else None)
    if isinstance(data,str): data=data.encode()
    c=http.client.HTTPConnection("127.0.0.1",PORT,timeout=60)
    c.request(method,path,body=data,headers=h)
    r=c.getresponse(); b=r.read(); hd=r.getheaders(); c.close()
    try: j=json.loads(b)
    except Exception: j=None
    TR.append("%s %s -> %s | body=%s | hdr=%s | resp=%s"%(method,path,r.status,(data or b'')[:200].decode(errors='replace') if len(data or b'')<400 else '<%d bytes>'%len(data),{k:('<redacted>' if k.lower()=='authorization' else v) for k,v in h.items() if k.lower()!='x-client-message-id'}, (b[:300].decode(errors='replace')) )+" | resp-hdr=%s"%[(k,v if k.lower()!='set-cookie' else v) for k,v in hd if k.lower() in('set-cookie','cache-control')])
    return r.status,hd,j,b
def hdr(hd,name):
    return [v for k,v in hd if k.lower()==name.lower()]
def sql(q):
    p=subprocess.run(["docker","exec",CT,"psql","-U","shopsphere","-d","shopsphere","-At","-F","|","-c",q],capture_output=True,text=True)
    if p.returncode!=0: raise Exception(p.stderr)
    return p.stdout.strip()
def sqlx(q):
    p=subprocess.run(["docker","exec",CT,"psql","-U","shopsphere","-d","shopsphere","-At","-F","|","-c",q],capture_output=True,text=True)
    return p.returncode,p.stdout.strip()+p.stderr.strip()
PW="StrongPass123"
_n=itertools.count(int(time.time())%100000)
def newuser(pw=PW,prefix="cpu"):
    n=next(_n); u="%s%d"%(prefix,n); 
    st,_,j,_=call("POST","/api/v1/auth/register",{"username":u,"email":u+"@example.test","password":pw,"confirmPassword":pw,"fullName":"QA User","phone":"09%08d"%(n%100000000)})
    assert st==201,(st,j)
    return u,j["data"]["id"] if "id" in j["data"] else j["data"]["userId"]
def login(u,pw=PW):
    st,hd,j,_=call("POST","/api/v1/auth/login",{"identifier":u,"password":pw})
    return st,hd,j
def tok(u,pw=PW):
    st,hd,j=login(u,pw); assert st==200,(st,j); return j["data"]["accessToken"]
def cp(token,cur,new,conf=None,extra=None,**kw):
    b={"currentPassword":cur,"newPassword":new,"confirmNewPassword":new if conf is None else conf}
    if extra: b.update(extra)
    return call("POST","/api/v1/auth/change-password",b,token=token,**kw)
def setup(nsess=3,pw=PW):
    u,uid=newuser(pw)
    toks=[tok(u,pw) for _ in range(nsess)]
    return u,uid,toks
def b64(b): return base64.urlsafe_b64encode(b).rstrip(b"=").decode()
SECRET=b"CHANGE_ME_LOCAL_ONLY_dev_signing_key_do_not_use"
def jwt(sub,iss="shopsphere",aud="shopsphere-api",exp=None,alg="HS256",secret=SECRET,roles=True,extra=None,drop=()):
    now=int(time.time())
    p={"sub":sub,"iss":iss,"aud":aud,"iat":now,"exp":now+900 if exp is None else exp,"jti":str(uuid.uuid4())}
    if roles: p["roles"]=["CUSTOMER"]; p["perms"]=["product:read"]
    if extra: p.update(extra)
    for d in drop: p.pop(d,None)
    h=b64(json.dumps({"alg":alg,"typ":"JWT"}).encode()); pl=b64(json.dumps(p).encode())
    si=h+"."+pl
    if alg=="none": return si+"."
    sig=hmac.new(secret,si.encode(),hashlib.sha256).digest()
    return si+"."+b64(sig)
def state(uid):
    return sql("select password_hash,coalesce(password_changed_at::text,''),failed_login_attempts,status,coalesce(locked_until::text,''),updated_at::text from identity.users where id='%s'"%uid)
def revoked(uid):
    return sql("select count(*) filter (where revoked_at is not null), count(*) from identity.refresh_tokens where user_id='%s'"%uid)
def events(uid,t="PASSWORD_CHANGED"):
    return sql("select count(*) from identity.user_security_events where user_id='%s' and event_type='%s'"%(uid,t))
results=[]
def rec(id_,ok,note=""):
    results.append((id_,"PASS" if ok else "FAIL",note)); print(("PASS " if ok else "FAIL ")+id_,note,flush=True)
