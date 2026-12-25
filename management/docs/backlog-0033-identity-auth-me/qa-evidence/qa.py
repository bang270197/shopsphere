import json, subprocess, hmac, hashlib, base64, time, uuid, sys, re, http.client
BASE=("localhost",18093); SECRET=b"CHANGE_ME_LOCAL_ONLY_dev_signing_key_do_not_use"
R={}
def psql(sql):
    return subprocess.run(["docker","exec","qa33-pg","psql","-U","shopsphere","-tAc",sql],capture_output=True,text=True).stdout.strip()
def req(method,path,token=None,headers=None,body=None,cmid=True,raw_auth=None):
    h={}
    if cmid is True: h["X-Client-Message-Id"]="qa-"+__import__("datetime").datetime.utcnow().strftime("%Y%m%d%H%M%S%f")[:17]
    elif cmid: h["X-Client-Message-Id"]=cmid
    if token: h["Authorization"]="Bearer "+token
    if raw_auth is not None: h["Authorization"]=raw_auth
    if headers: h.update(headers)
    b=None
    if body is not None: b=json.dumps(body); h["Content-Type"]="application/json"
    c=http.client.HTTPConnection(*BASE); c.request(method,path,b,h); r=c.getresponse(); t=r.read().decode()
    try: j=json.loads(t)
    except Exception: j=None
    return r.status,dict((k.lower(),v) for k,v in r.getheaders()),j,t
def b64(b): return base64.urlsafe_b64encode(b).rstrip(b"=").decode()
def jwt(claims,alg="HS256",secret=SECRET,sig=None,header=None):
    hd=header or {"alg":alg,"typ":"JWT"}
    p=b64(json.dumps(hd).encode())+"."+b64(json.dumps(claims).encode())
    if alg=="none": return p+"."
    s=hmac.new(secret,p.encode(),hashlib.sha256).digest()
    return p+"."+(sig if sig is not None else b64(s))
def claims(sub,**kw):
    n=int(time.time()); c={"sub":sub,"iss":"shopsphere","aud":"shopsphere-api","iat":n,"exp":n+900,"roles":["CUSTOMER"],"perms":[],"jti":str(uuid.uuid4())}
    c.update(kw); 
    return {k:v for k,v in c.items() if v is not None}
def rec(tc,ok,note,ev=None):
    R.setdefault(tc,[]).append((ok,note)); print(("PASS " if ok else "FAIL ")+tc+" "+note+(("\n    "+str(ev)[:400]) if (ev is not None and not ok) else ""))
def reg(u):
    return req("POST","/api/v1/auth/register",body={"username":u,"email":u+"@example.test","password":"Passw0rd!Aa1","confirmPassword":"Passw0rd!Aa1","fullName":"Demo "+u,"phone":"0901234567"})
def login(u,pw="Passw0rd!Aa1"):
    return req("POST","/api/v1/auth/login",body={"identifier":u,"password":pw})
def uid(u): return psql(f"select id from identity.users where username='{u}'")
ENV_KEYS={"success","code","message","data","timestamp"}
def sel(): pass
