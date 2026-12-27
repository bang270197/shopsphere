from h import *
u,uid,toks=setup(1)
def code(token):
    st,_,j,_=call("POST","/api/v1/auth/change-password",{"currentPassword":PW,"newPassword":"NewPassword456","confirmNewPassword":"NewPassword456"},token=token)
    return st,(j["error"]["code"] if j and "error" in j else None)
now=int(time.time())
exp=[("exp-10s",code(jwt(uid,exp=now-10,extra={"iat":now-910}))),("exp now",code(jwt(uid,exp=now,extra={"iat":now-900}))),("exp 1h ago",code(jwt(uid,exp=now-3600,extra={"iat":now-4500})))]
rec("CP-14 expired (valid iat<exp) 401 ACCESS_TOKEN_EXPIRED",all(r==(401,"ACCESS_TOKEN_EXPIRED") for _,r in exp),str(exp))
print("exp<iat (malformed):",code(jwt(uid,exp=now-10)))
print("nbf future:",code(jwt(uid,extra={"nbf":now+3600})))
# access token valid 15 min: check exp-iat of real token
import base64
pl=json.loads(base64.urlsafe_b64decode(toks[0].split(".")[1]+"=="))
print("real token ttl",pl["exp"]-pl["iat"])
# CP-18 forced ACTIVE + locked_until future
sql("update identity.users set locked_until=now()+interval '10 minutes', failed_login_attempts=3 where id='%s'"%uid)
lu0=sql("select locked_until from identity.users where id='%s'"%uid)
st,hd,j,_=cp(toks[0],PW,"NewPassword456")
s=state(uid).split("|")
rec("CP-18 ACTIVE + locked_until future -> 200, locked_until unchanged, counter 0",st==200 and s[4]==lu0 and s[2]=="0" and s[3]=="ACTIVE",str(st)+" lu0=%s lu1=%s"%(lu0,s[4]))
# QA-01: lock produced by real login lockout
u,uid,toks=setup(1)
for i in range(5): login(u,"badpassword-%d"%i)
s=state(uid).split("|")
st,_,j,_=cp(toks[0],PW,"NewPassword456")
stm,_,jm,_=call("GET","/api/v1/auth/me",token=toks[0])
print("QA-01 real login lockout: status=%s locked_until=%s; change-password -> %s %s ; /me -> %s %s"%(s[3],s[4],st,j and j.get("error",{}).get("code"),stm,jm and jm.get("error",{}).get("code")))
rec("QA-01 user locked by 5 real wrong logins can change password (ADR 0022 pt 4 intent)",st==200,"DB status=%s -> change-password %s %s ; /me %s"%(s[3],st,j and j.get("error",{}).get("code"),stm))
flush("t2d.txt")
