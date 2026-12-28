import sys; sys.path.insert(0,"/private/tmp/claude-502/-Users-nguyenngocbang-Main-vibecode-shopsphere-management/4c681eef-59d7-4a13-8a9c-76e34272312d/scratchpad")
from ud import *
import secrets
C1=uid("customer01"); LK=uid("customer02"); MU=uid("multi01"); NR=uid("norole01"); ST=uid("staff01")
opaque=b64(secrets.token_bytes(32)); print("opaque len",len(opaque))
s,h,j,t=call(P+C1,tok=opaque); rec("UD-07",s==401 and err(j)=="UNSUPPORTED_TOKEN_TYPE" and nostore(h),"refresh-shaped opaque 43-char: %s %s"%(s,err(j)))
# jwt w/o roles/perms claims
def jwt2(drop):
    e=int(time.time())+900; c={"sub":str(uuid.uuid4()),"iss":"shopsphere","aud":["shopsphere-api"],"iat":e-900,"exp":e,"roles":["ADMIN"],"perms":["user:read"]}
    for d in drop: c.pop(d)
    hh=b64(json.dumps({"alg":"HS256","typ":"JWT"}).encode()); p=b64(json.dumps(c).encode())
    return hh+"."+p+"."+b64(hmac.new(SECRET,(hh+"."+p).encode(),hashlib.sha256).digest())
for d in (["roles"],["perms"],["aud"],["iss"],["sub"]):
    s,h,j,t=call(P+C1,tok=jwt2(d)); print("  missing claim",d,"->",s,err(j))
s,h,j,t=call(P+C1,tok=jwt(["user:read"],["ADMIN"],iss="evil")); print("  wrong iss ->",s,err(j))
# alg none
hh=b64(json.dumps({"alg":"none","typ":"JWT"}).encode()); pp=b64(json.dumps({"sub":str(uuid.uuid4()),"iss":"shopsphere","aud":["shopsphere-api"],"iat":int(time.time()),"exp":int(time.time())+900,"roles":["ADMIN"],"perms":["user:read"]}).encode())
s,h,j,t=call(P+C1,tok=hh+"."+pp+"."); rec("QA-01",s==401,"alg=none token -> %s %s"%(s,err(j)))
# UD-16 refined
allowed={"id","username","email","status","roles","createdAt","updatedAt","lastLoginAt","passwordChangedAt"}
bad=[];hashhits=[]
for u in [C1,LK,MU,NR,ST]:
    s,h,j,t=call(P+u)
    if set(j["data"])-allowed or set(j)-{"success","data","timestamp"}: bad.append(u)
    for w in ["$2a","FAKEHASH","failedLogin","failed_login","lockedUntil","locked_until","deletedAt","deleted_at","password_hash","passwordHash","version","refresh","accessToken","session"]:
        if w.lower() in t.lower(): hashhits.append((u,w))
rec("UD-16",not bad and not hashhits,"exact key whitelist on 5 users (LOCKED user has failed_login_attempts=3 and locked_until set in DB): extra keys=%s forbidden-token hits=%s; scanned word 'password' only matches key passwordChangedAt"%(bad,hashhits))
# UD-29
tokL=jwt(["user:read"],["ADMIN"],sub=LK); s,h,j,t=call(P+C1,tok=tokL)
rec("UD-29",s==200,"ADMIN-claim token whose sub=%s is a LOCKED user (customer02): %s (ADR 0024 behavior: still valid until exp)"%(LK[:8],s))
tokD=jwt(["user:read"],["ADMIN"],sub=str(uuid.uuid4())); s,h,j,t=call(P+C1,tok=tokD); print("  token sub of nonexistent user ->",s)
# UD-26: stop DB
os.environ["DOCKER_HOST"]="unix://"+os.path.expanduser("~/.kiri/run/docker.sock")
subprocess.run(["docker","stop","qa39-pg"],capture_output=True)
t0=time.time(); s,h,j,t=call(P+C1); print("  DB down ->",s,err(j),"%.1fs"%(time.time()-t0),h.get("cache-control"),t[:300])
s503=(s,err(j))
s2,h2,j2,t2=call(P+"abc"); print("  DB down, bad id ->",s2,err(j2))
s3,h3,j3,t3=call(P+C1,tok=CUST); print("  DB down, customer ->",s3,err(j3))
subprocess.run(["docker","start","qa39-pg"],capture_output=True); time.sleep(8)
for i in range(10):
    s4,h4,j4,t4=call(P+C1)
    if s4==200: break
    time.sleep(3)
rec("UD-26",s503==(503,"SERVICE_UNAVAILABLE") and s2==400 and s3==403,"real DB stop: detail %s; bad id (no DB needed) %s; customer %s; after restart %s"%(s503,s2,s3,s4))
print("FAILS:",[i for i,o,n in RES if not o])
