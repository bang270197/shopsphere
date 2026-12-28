import json,hmac,hashlib,base64,time,uuid,urllib.request,urllib.error,datetime,sys
BASE="http://localhost:18083/api/v1/users"
SECRET=b"<redacted-local-dev-secret>"
def b64(b): return base64.urlsafe_b64encode(b).rstrip(b"=").decode()
def jwt(perms,roles,exp=None,sub=None,secret=SECRET,iss="shopsphere"):
    h=b64(json.dumps({"alg":"HS256","typ":"JWT"}).encode())
    p=b64(json.dumps({"sub":sub or str(uuid.uuid4()),"iss":iss,"aud":["shopsphere-api"],"iat":(exp or int(time.time())+900)-900,"exp":exp or int(time.time())+900,"roles":roles,"perms":perms}).encode())
    sig=b64(hmac.new(secret,(h+"."+p).encode(),hashlib.sha256).digest())
    return h+"."+p+"."+sig
ADMIN=jwt(["user:read","user:update"],["ADMIN"])
CUST=jwt(["product:read","order:create"],["CUSTOMER"])
EXPIRED=jwt(["user:read"],["ADMIN"],exp=int(time.time())-60)
n=[0]
def cmid():
    n[0]+=1
    return "qa38-"+datetime.datetime.utcnow().strftime("%Y%m%d%H%M%S")+"%03d"%(n[0]%1000)
def call(q="",tok=ADMIN,hdr=True,auth=None,extra=None):
    url=BASE+(("?"+q) if q else "")
    r=urllib.request.Request(url)
    if hdr: r.add_header("X-Client-Message-Id",cmid())
    if auth is not None: r.add_header("Authorization",auth)
    elif tok: r.add_header("Authorization","Bearer "+tok)
    for k,v in (extra or {}).items(): r.add_header(k,v)
    try:
        x=urllib.request.urlopen(r); code=x.status; body=x.read(); h=x.headers
    except urllib.error.HTTPError as e:
        code=e.code; body=e.read(); h=e.headers
    try: j=json.loads(body)
    except Exception: j=None
    return code,h,j,body.decode(errors="replace")
results={}
def rec(id,ok,note,ev=""):
    results[id]=(ok,note)
    print(("PASS " if ok else "FAIL ")+id+" | "+note+(" | "+ev if ev else ""))
def items(j): return j["data"]["items"]
def pg(j): return j["data"]["pagination"]
def names(j): return [i["username"] for i in items(j)]
def err(j): return j["error"]["code"] if j and "error" in j else None
