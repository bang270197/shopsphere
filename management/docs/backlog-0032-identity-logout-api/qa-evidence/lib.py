import json, urllib.request, time, hmac, hashlib, base64, subprocess, datetime, uuid
BASE="http://127.0.0.1:28932"
SECRET=b"<redacted-local-secret>"
def cid(p="qa"): return p+"-"+datetime.datetime.utcnow().strftime("%Y%m%d%H%M%S%f")[:17]
def req(method, path, headers=None, body=None, cmid=True, raw=None):
    h=dict(headers or {})
    if cmid is True: h["X-Client-Message-Id"]=cid()
    elif cmid: h["X-Client-Message-Id"]=cmid
    data=raw if raw is not None else (json.dumps(body).encode() if body is not None else None)
    if body is not None and "Content-Type" not in h: h["Content-Type"]="application/json"
    r=urllib.request.Request(BASE+path, data=data, method=method, headers=h)
    try:
        resp=urllib.request.urlopen(r); code=resp.status; hd=resp.headers; txt=resp.read().decode()
    except urllib.error.HTTPError as e:
        code=e.code; hd=e.headers; txt=e.read().decode()
    try: j=json.loads(txt)
    except Exception: j=None
    return code, hd, j, txt
def b64(b): return base64.urlsafe_b64encode(b).rstrip(b"=").decode()
def jwt(claims, secret=SECRET, alg="HS256", header=None):
    hd=header or {"alg":alg,"typ":"JWT"}
    s=b64(json.dumps(hd).encode())+"."+b64(json.dumps(claims).encode())
    if alg=="none": return s+"."
    return s+"."+b64(hmac.new(secret,s.encode(),hashlib.sha256).digest())
def psql(sql):
    return subprocess.run(["docker","exec","qa32b-pg","psql","-U","shopsphere","-d","shopsphere","-At","-F","|","-c",sql],capture_output=True,text=True).stdout.strip()
def register(u):
    return req("POST","/api/v1/auth/register",body={"username":u,"email":u+"@example.com","password":"StrongPass123","confirmPassword":"StrongPass123","fullName":"Nguyen Van A","phone":"0912345678"})
def login(u, cookie=None):
    return req("POST","/api/v1/auth/login",body={"identifier":u,"password":"StrongPass123"})
def tok(u):
    c,h,j,t=login(u); return j["data"]["accessToken"], h.get("Set-Cookie")
def uid(u): return psql("select id from identity.users where username='%s'"%u)
