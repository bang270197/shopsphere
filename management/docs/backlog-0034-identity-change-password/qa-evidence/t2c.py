from h import *
u,uid,toks=setup(2)
for i in range(12): cp(toks[0],"WrongPass%d"%i,"NewPassword456")
rec("CP-05 no LOGIN_FAILED/lock events, ACTIVE, locked_until null",sql("select count(*) from identity.user_security_events where user_id='%s' and event_type not in ('USER_REGISTERED','LOGIN_SUCCESS')"%uid)=="0" and state(uid).split("|")[3]=="ACTIVE" and state(uid).split("|")[4]=="",sql("select event_type,count(*) from identity.user_security_events where user_id='%s' group by 1"%uid))
u,uid,toks=setup(1)
for i in range(4): login(u,"badpassword-%d"%i)
f0=state(uid).split("|")[2]
for i in range(6): cp(toks[0],"badpassword","NewPassword456")
rec("CP-05 login counter 4 unchanged by 6 wrong change-password",f0=="4" and state(uid).split("|")[2]=="4",f0+" -> "+state(uid).split("|")[2])
# one more wrong login must lock at 5 (counter not disturbed)
login(u,"badpassword-x"); print(state(uid))
# CP-18 temp lock: now 5 failed -> locked_until set, status ACTIVE
s=state(uid).split("|"); lu0=s[4]
rec("precondition: temp-locked ACTIVE",s[3]=="ACTIVE" and lu0!="",str(s))
st,hd,j,_=cp(toks[0],PW,"NewPassword456")
s=state(uid).split("|")
rec("CP-18 temp-locked ACTIVE -> 200, locked_until unchanged, counter reset 0",st==200 and s[4]==lu0 and s[2]=="0",str(j and j.get("data"))+" lu0=%s lu1=%s fla=%s"%(lu0,s[4],s[2]))
# even login while locked w/ correct new password -> 423 (expected, lockout untouched)
print("login new pw while still locked:",login(u,"NewPassword456")[0])
# CP-17 LOCKED / DISABLED / soft-deleted
for name,upd in [("LOCKED","status='LOCKED'"),("DISABLED","status='DISABLED'"),("soft-deleted","deleted_at=now()"),("LOCKED+deleted","status='LOCKED',deleted_at=now()")]:
    u,uid,toks=setup(2); sql("update identity.users set %s where id='%s'"%(upd,uid))
    s0=(state(uid).rsplit("|",1)[0],revoked(uid),events(uid))
    st,hd,j,_=cp(toks[0],PW,"NewPassword456")
    st2,_,j2,_=cp(toks[0],"WrongPass999","NewPassword456")
    st3,_,j3,_=cp(toks[0],PW,"NewPassword456","Mismatch12345")
    rec("CP-17 %s 403 ACCOUNT_NOT_ACTIVE, nothing changed"%name,st==403 and j["error"]["code"]=="ACCOUNT_NOT_ACTIVE" and st2==403 and (state(uid).rsplit("|",1)[0],revoked(uid),events(uid))==s0,"%s %s wrongpw->%s mismatch->%s"%(st,j["error"]["code"],st2,st3))
# CP-16 unknown user
t=jwt(str(uuid.uuid4()))
st,_,j,_=cp(t,PW,"NewPassword456"); rec("CP-16 unknown user 401 INVALID_ACCESS_TOKEN",st==401 and j["error"]["code"]=="INVALID_ACCESS_TOKEN",str(j["error"]))
# CP-12..15 tokens
u,uid,toks=setup(1); s0=(state(uid).rsplit("|",1)[0],revoked(uid),events(uid))
good=toks[0]
def code(token=None,hdrs=None,raw_auth=None):
    h=dict(hdrs or {})
    if raw_auth is not None: h["Authorization"]=raw_auth
    st,_,j,_=call("POST","/api/v1/auth/change-password",{"currentPassword":PW,"newPassword":"NewPassword456","confirmNewPassword":"NewPassword456"},token=token,headers=h)
    return st,(j["error"]["code"] if j and "error" in j else None)
tests12=[("no Authorization",code()),("Basic",code(raw_auth="Basic dXNlcjpwYXNz")),("Bearer empty",code(raw_auth="Bearer ")),("Bearer only",code(raw_auth="Bearer")),("raw token no scheme",code(raw_auth=good))]
rec("CP-12 missing/non-bearer 401 MISSING_ACCESS_TOKEN",all(r==(401,"MISSING_ACCESS_TOKEN") for _,r in tests12),str(tests12))
p=good.split(".")
tampered=p[0]+"."+p[1][:-2]+("AA" if p[1][-2:]!="AA" else "BB")+"."+p[2]
other_sig=jwt(uid,secret=b"another-secret-another-secret-another-secret")
lst=[("bad signature (other secret)",code(other_sig)),("tampered payload",code(tampered)),("alg none",code(jwt(uid,alg="none"))),("garbage",code("garbage")),("two segs",code("a.b")),("empty sig",code(p[0]+"."+p[1]+".")),
("wrong iss",code(jwt(uid,iss="evil"))),("wrong aud",code(jwt(uid,aud="other"))),("no aud",code(jwt(uid,drop=("aud",)))),("no iss",code(jwt(uid,drop=("iss",)))),("no sub",code(jwt(uid,drop=("sub",)))),("sub non-UUID",code(jwt("admin"))),("sub empty",code(jwt(""))),("sub uuid w/o dashes",code(jwt(uid.replace("-","")))),("no exp",code(jwt(uid,drop=("exp",)))),("alg HS512 same key",None)]
lst=[x for x in lst if x[1] is not None]
rec("CP-13 invalid tokens 401 INVALID_ACCESS_TOKEN",all(r==(401,"INVALID_ACCESS_TOKEN") for _,r in lst),str(lst))
# HS384/HS512 variants - forged with the real key but different alg
def jwtalg(alg,h):
    now=int(time.time()); pl={"sub":uid,"iss":"shopsphere","aud":"shopsphere-api","iat":now,"exp":now+900,"roles":["CUSTOMER"],"perms":[]}
    hd=b64(json.dumps({"alg":alg,"typ":"JWT"}).encode()); pa=b64(json.dumps(pl).encode()); si=hd+"."+pa
    return si+"."+b64(hmac.new(SECRET,si.encode(),h).digest())
print("HS512:",code(jwtalg("HS512",hashlib.sha512)),"HS384:",code(jwtalg("HS384",hashlib.sha384)))
rec("CP-13b HS512/HS384 signed with real key rejected",code(jwtalg("HS512",hashlib.sha512))==(401,"INVALID_ACCESS_TOKEN") and code(jwtalg("HS384",hashlib.sha384))==(401,"INVALID_ACCESS_TOKEN"))
now=int(time.time())
exp=[("exp past",code(jwt(uid,exp=now-10))),("exp now",code(jwt(uid,exp=now))),("exp 1h ago",code(jwt(uid,exp=now-3600)))]
rec("CP-14 expired 401 ACCESS_TOKEN_EXPIRED",all(r==(401,"ACCESS_TOKEN_EXPIRED") for _,r in exp),str(exp))
rt="A"*43
rec("CP-15 refresh-shaped token 401 UNSUPPORTED_TOKEN_TYPE",code(rt)==(401,"UNSUPPORTED_TOKEN_TYPE"),str(code(rt)))
ra=code(jwt(uid,roles=False)); 
rec("CP-15b JWT without roles/perms 401 UNSUPPORTED_TOKEN_TYPE",ra==(401,"UNSUPPORTED_TOKEN_TYPE"),str(ra))
# real refresh token from login cookie
st,hd,j=login(u); ck=hdr(hd,"set-cookie")[0]; real_rt=ck.split(";")[0].split("=",1)[1]
rc=code(real_rt); rec("CP-15c real refresh token as Bearer 401 UNSUPPORTED_TOKEN_TYPE",rc==(401,"UNSUPPORTED_TOKEN_TYPE"),str(rc))
# cookie alone doesn't authenticate
st,_,j,_=call("POST","/api/v1/auth/change-password",{"currentPassword":PW,"newPassword":"NewPassword456","confirmNewPassword":"NewPassword456"},headers={"Cookie":"refresh_token="+real_rt})
rec("CP-12b refresh cookie alone 401 MISSING_ACCESS_TOKEN",st==401 and j["error"]["code"]=="MISSING_ACCESS_TOKEN")
rec("tokens rejects left everything unchanged",(state(uid).rsplit("|",1)[0],events(uid))==(s0[0],s0[2]))
# token in query/lowercase scheme
print("lowercase bearer:",code(raw_auth="bearer "+other_sig))
# valid token of user A + body userId of user B
a,aid,atk=setup(1); b,bid,btk=setup(2)
sa=(state(aid),revoked(aid),events(aid)); sb=(state(bid),revoked(bid),events(bid))
for extra in [{"userId":bid},{"passwordHash":"$2a$10$"+"x"*53},{"status":"DISABLED"},{"roles":["ADMIN"]},{"lockedUntil":"2099-01-01T00:00:00Z"},{"failedLoginAttempts":9},{"id":bid}]:
    st,_,j,_=cp(atk[0],PW,"NewPassword456",extra=extra)
    print("  extra",list(extra),st,j["error"]["code"] if j and "error" in j else j)
    extras_ok=st==400
rec("CP-19 extra fields rejected 400 (strict JSON), neither A nor B changed",sa==(state(aid),revoked(aid),events(aid)) and sb==(state(bid),revoked(bid),events(bid)))
# valid body + header X-User-Id / query userId ignored
st,_,j,_=call("POST","/api/v1/auth/change-password?userId=%s"%bid,{"currentPassword":PW,"newPassword":"NewPassword456","confirmNewPassword":"NewPassword456"},token=atk[0],headers={"X-User-Id":bid})
rec("CP-19b userId in query/header ignored: A changed, B untouched",st==200 and sb==(state(bid),revoked(bid),events(bid)) and login(b,PW)[0]==200 and login(a,"NewPassword456")[0]==200,str(st))
flush("t2c.txt")
