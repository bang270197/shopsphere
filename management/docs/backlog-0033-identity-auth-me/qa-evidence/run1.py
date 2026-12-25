import sys; sys.path.insert(0,sys.path[0])
from qa import *
import datetime
ME="/api/v1/auth/me"
def err(r,status,code,tc,label,expect_nostore=True):
    s,h,j,t=r
    ok = s==status and j and j.get("success") is False and j["error"]["code"]==code and set(j["error"].keys())>={"code","message"} and "timestamp" in j
    if expect_nostore: ok = ok and "no-store" in h.get("cache-control","")
    rec(tc,bool(ok),f"{label}: {s} {j and j.get('error',{}).get('code')} msg={j and j.get('error',{}).get('message')!r}",t)
    return ok
U="qa_user01"; reg(U); uid1=uid(U)
# ME-17 before login
s,h,j,t=login(U); tok=j["data"]["accessToken"]
# Need pre-login null: register a second user and forge token for them
U2="qa_user02"; reg(U2); id2=uid(U2); print("lastlogin2:",psql(f"select last_login_at from identity.users where id='{id2}'") or "NULL")
t2=jwt(claims(id2))
s,h,j,t_=req("GET",ME,t2)
rec("ME-17",s==200 and j["data"]["lastLoginAt"] is None and "lastLoginAt" in t_,f"never-logged-in lastLoginAt null: {s} {t_}",t_)
# ME-01
s,h,j,t_=req("GET",ME,tok)
d=j["data"] if j else {}
ok=s==200 and j["success"] is True and set(d.keys())=={"id","username","email","status","roles","createdAt","lastLoginAt"} and d["id"]==uid1 and d["username"]==U and d["email"]==U+"@example.test" and d["status"]=="ACTIVE" and d["roles"]==["CUSTOMER"] and "no-store" in h.get("cache-control","") and re.fullmatch(r"\d{4}-\d\d-\d\dT[\d:.]+Z",j["timestamp"])
rec("ME-01",bool(ok),f"{s} {t_} CC={h.get('cache-control')}",t_)
print(t_); print(h)
# ME-18
dbl=psql(f"select to_char(last_login_at at time zone 'UTC','YYYY-MM-DD\"T\"HH24:MI:SS.MS\"Z\"') from identity.users where id='{uid1}'")
rec("ME-18",d["lastLoginAt"] is not None and d["lastLoginAt"]==dbl,f"api={d['lastLoginAt']} db={dbl}")
# createdAt matches DB
dbc=psql(f"select to_char(created_at at time zone 'UTC','YYYY-MM-DD\"T\"HH24:MI:SS.MS\"Z\"') from identity.users where id='{uid1}'")
print("createdAt api/db",d["createdAt"],dbc)
# ME-19
bad=["password","hash","failed","locked","deleted","version","permission","perms","token","fullName","phone"]
low=t_.lower()
hits=[b for b in bad if b in low]
rec("ME-19",not [x for x in hits if x not in ("fullname","phone")] ,f"sensitive scan hits={hits}; also token string {tok[:20]} in body? {tok[:20] in t_}")
# ME-02
err(req("GET",ME),401,"MISSING_ACCESS_TOKEN","ME-02","no Authorization")
err(req("GET",ME,raw_auth="Basic dXNlcjpwYXNz"),401,"MISSING_ACCESS_TOKEN","ME-02","Basic scheme")
err(req("GET",ME,raw_auth="Bearer"),401,"MISSING_ACCESS_TOKEN","ME-02","Bearer no token")
err(req("GET",ME,raw_auth="Bearer "),401,"MISSING_ACCESS_TOKEN","ME-02","Bearer + space only")
err(req("GET",ME,raw_auth="bearer "+tok),401,"MISSING_ACCESS_TOKEN","ME-02","lowercase bearer (observe)") if False else None
r=req("GET",ME,raw_auth="bearer "+tok); print("lowercase bearer ->",r[0],r[3][:150])
# ME-03
c=claims(uid1)
bad_tokens={
 "wrong secret":jwt(c,secret=b"another-secret-another-secret-another-secret"),
 "tampered payload":(lambda g:g.split(".")[0]+"."+b64(json.dumps(claims(id2)).encode())+"."+g.split(".")[2])(tok),
 "alg none":jwt(c,alg="none"),
 "alg none empty sig variant":jwt(c,alg="none")[:-1],
 "garbage":"not.a.jwt",
 "garbage2":"%%%%",
 "HS512 w/ right key":None,
 "truncated sig":tok[:-6],
 "empty sig":tok.rsplit(".",1)[0]+".",
}
# HS512 with correct secret
p=b64(json.dumps({"alg":"HS512","typ":"JWT"}).encode())+"."+b64(json.dumps(c).encode())
bad_tokens["HS512 w/ right key"]=p+"."+b64(hmac.new(SECRET,p.encode(),hashlib.sha512).digest())
for k,v in bad_tokens.items(): err(req("GET",ME,v),401,"INVALID_ACCESS_TOKEN","ME-03",k)
# ME-04
n=int(time.time())
err(req("GET",ME,jwt(claims(uid1,iat=n-2000,exp=n-1000))),401,"ACCESS_TOKEN_EXPIRED","ME-04","expired 1000s ago")
err(req("GET",ME,jwt(claims(uid1,iat=n-100,exp=n-2))),401,"ACCESS_TOKEN_EXPIRED","ME-04","expired 2s ago (no skew)")
r=req("GET",ME,jwt(claims(uid1,nbf=n+3600))); print("nbf future ->",r[0],r[2] and r[2]["error"]["code"])
# ME-05
err(req("GET",ME,jwt(claims(uid1,iss="evil"))),401,"INVALID_ACCESS_TOKEN","ME-05","wrong iss")
err(req("GET",ME,jwt(claims(uid1,aud="other-api"))),401,"INVALID_ACCESS_TOKEN","ME-05","wrong aud")
err(req("GET",ME,jwt(claims(uid1,aud=None))),401,"INVALID_ACCESS_TOKEN","ME-05","missing aud")
err(req("GET",ME,jwt(claims(uid1,iss=None))),401,"INVALID_ACCESS_TOKEN","ME-05","missing iss")
r=req("GET",ME,jwt(claims(uid1,aud=["other","shopsphere-api"]))); print("aud array containing right ->",r[0])
# ME-06
err(req("GET",ME,jwt(claims(None))),401,"INVALID_ACCESS_TOKEN","ME-06","missing sub")
err(req("GET",ME,jwt(claims("not-a-uuid"))),401,"INVALID_ACCESS_TOKEN","ME-06","sub non-uuid")
err(req("GET",ME,jwt(claims(uid1.replace("-","")))),401,"INVALID_ACCESS_TOKEN","ME-06","sub uuid w/o hyphens")
err(req("GET",ME,jwt(claims(12345))),401,"INVALID_ACCESS_TOKEN","ME-06","sub numeric")
err(req("GET",ME,jwt(claims(" "+uid1))),401,"INVALID_ACCESS_TOKEN","ME-06","sub with space")
err(req("GET",ME,jwt(claims("' or 1=1 --"))),401,"INVALID_ACCESS_TOKEN","ME-06","sub sqli string")
err(req("GET",ME,jwt(claims(None,exp=None))),401,"INVALID_ACCESS_TOKEN","ME-06","missing sub+exp") 
err(req("GET",ME,jwt(claims(uid1,exp=None))),401,"INVALID_ACCESS_TOKEN","ME-04/06","missing exp")
# ME-07
rt=re.search(r"refresh_token=([^;]+)",login(U)[1]["set-cookie"]).group(1)
err(req("GET",ME,rt),401,"UNSUPPORTED_TOKEN_TYPE","ME-07","refresh token in Bearer")
err(req("GET",ME,jwt(claims(uid1,roles=None))),401,"UNSUPPORTED_TOKEN_TYPE","ME-07","JWT w/o roles claim")
err(req("GET",ME,jwt(claims(uid1,perms=None))),401,"UNSUPPORTED_TOKEN_TYPE","ME-07","JWT w/o perms claim")
# ME-08
err(req("GET",ME,jwt(claims(str(uuid.uuid4())))),401,"INVALID_ACCESS_TOKEN","ME-08","unknown user")
err(req("GET",ME,jwt(claims("00000000-0000-0000-0000-000000000000"))),401,"INVALID_ACCESS_TOKEN","ME-08","nil uuid")
# ME-09..12
def setdb(sql): return psql(sql)
T=jwt(claims(uid1))
for st,tc in (("LOCKED","ME-09"),("DISABLED","ME-10")):
    setdb(f"update identity.users set status='{st}' where id='{uid1}'")
    err(req("GET",ME,T),403,"ACCOUNT_NOT_ACTIVE",tc,st)
setdb(f"update identity.users set status='ACTIVE' where id='{uid1}'")
for st in ("ACTIVE","LOCKED","DISABLED"):
    setdb(f"update identity.users set status='{st}', deleted_at=now() where id='{uid1}'")
    err(req("GET",ME,T),403,"ACCOUNT_NOT_ACTIVE","ME-11","soft-deleted status="+st)
setdb(f"update identity.users set status='ACTIVE', deleted_at=NULL where id='{uid1}'")
s,h,j,t_=req("GET",ME,T); rec("ME-11b",s==200,f"restored -> {s}")
setdb(f"update identity.users set locked_until=now()+interval '15 minutes', failed_login_attempts=5 where id='{uid1}'")
s,h,j,t_=req("GET",ME,T); rec("ME-12",s==200 and j["data"]["status"]=="ACTIVE" and "locked" not in t_.lower(),f"temp lock -> {s} {t_}")
s2=login(U)[0]; print("login while temp-locked ->",s2)
setdb(f"update identity.users set locked_until=NULL, failed_login_attempts=0 where id='{uid1}'")
# ME-13..16
TOK=login(U)[2]["data"]["accessToken"]
rolecnt=lambda: req("GET",ME,TOK)[2]["data"]["roles"]
before=rolecnt()
setdb(f"insert into identity.user_roles(user_id,role_id) select '{uid1}',id from identity.roles where code='STAFF'")
after=rolecnt(); claim_roles=json.loads(base64.urlsafe_b64decode(TOK.split('.')[1]+"==")).get("roles")
rec("ME-13",before==["CUSTOMER"] and after==["CUSTOMER","STAFF"] and claim_roles==["CUSTOMER"],f"before={before} after={after} jwtclaim={claim_roles}")
setdb(f"insert into identity.user_roles(user_id,role_id) select '{uid1}',id from identity.roles where code='ADMIN'")
r3=rolecnt(); rec("ME-16",r3==["ADMIN","CUSTOMER","STAFF"],f"sorted by code: {r3}")
setdb(f"update identity.user_roles set deleted_at=now() where user_id='{uid1}' and role_id=(select id from identity.roles where code='STAFF')")
r4=rolecnt(); rec("ME-14a",r4==["ADMIN","CUSTOMER"],f"revoked STAFF -> {r4}")
setdb("update identity.roles set deleted_at=now() where code='ADMIN'")
r5=rolecnt(); rec("ME-14b",r5==["CUSTOMER"],f"soft-deleted role ADMIN -> {r5}")
setdb("update identity.roles set deleted_at=NULL where code='ADMIN'")
r5b=rolecnt(); print("restored ADMIN ->",r5b)
setdb(f"update identity.user_roles set deleted_at=now() where user_id='{uid1}'")
r6=rolecnt(); rec("ME-15",r6==[],f"no roles -> {r6}")
# re-add to a clean state
setdb(f"update identity.user_roles set deleted_at=NULL where user_id='{uid1}' and role_id=(select id from identity.roles where code='CUSTOMER')")
# ME-20
other=reg("qa_user03")[2]["data"]["id"]
s,h,j,t_=req("GET",ME+f"?userId={other}&id={other}",TOK,headers={"X-User-Id":other,"X-Forwarded-User":other,"userId":other})
rec("ME-20",s==200 and j["data"]["id"]==uid1,f"query/header userId ignored: {s} id={j['data']['id'] if j else None}")
s,h,j,t_=req("GET",ME,TOK,body={"userId":other}); rec("ME-20b",s==200 and j["data"]["id"]==uid1,f"GET with body userId: {s}")
# ME-22
err(req("GET",ME,TOK,cmid=False),400,"CLIENT_MESSAGE_ID_INVALID","ME-22","missing CMID",False)
err(req("GET",ME,TOK,cmid="abc"),400,"CLIENT_MESSAGE_ID_INVALID","ME-22","bad CMID",False)
err(req("GET",ME,TOK,cmid="qa-20261399999999999"),400,"CLIENT_MESSAGE_ID_INVALID","ME-22","bad CMID date",False)
err(req("GET",ME,cmid=False),400,"CLIENT_MESSAGE_ID_INVALID","ME-22","missing CMID AND missing auth -> 400 first",False)
# ME-23 envelope sameness
shapes=set()
for r in [req("GET",ME),req("GET",ME,"x.y.z"),req("GET",ME,jwt(claims(uid1,exp=n-5,iat=n-900))),req("GET",ME,rt)]:
    shapes.add((r[0]>=400, tuple(sorted(r[2].keys())), tuple(sorted(r[2]["error"].keys())), r[1]["content-type"].split(";")[0], "no-store" in r[1]["cache-control"]))
setdb(f"update identity.users set status='LOCKED' where id='{uid1}'")
r=req("GET",ME,jwt(claims(uid1))); shapes.add((True,tuple(sorted(r[2].keys())),tuple(sorted(r[2]["error"].keys())),r[1]["content-type"].split(";")[0],"no-store" in r[1]["cache-control"]))
setdb(f"update identity.users set status='ACTIVE' where id='{uid1}'")
rec("ME-23",len(shapes)==1,f"distinct envelope shapes={shapes}")
# ME-24
for m in ("POST","PUT","DELETE","PATCH","OPTIONS","HEAD"):
    r=req(m,ME,TOK,body={} if m in("POST","PUT","PATCH") else None); 
    print(m,r[0],r[3][:120])
    rec("ME-24",r[0]!=200,f"{m} /auth/me -> {r[0]} {r[2] and r[2].get('error',{}).get('code')}")
# ME-25 other endpoints closed
for p in ("/api/v1/users","/api/v1/products","/api/v1/auth/refresh","/api/v1/admin","/api/v1/auth/me/","/api/v1/auth/me/x","/api/v1/auth/ME","/api/v1/auth/me.json","/api/v1/auth//me"):
    r=req("GET",p,TOK); print("GET",p,r[0],(r[2] or {}).get("error",{}).get("code") if r[2] else r[3][:60])
    rec("ME-25c",r[0]!=200,f"GET {p} -> {r[0]}")
json.dump({k:[(o,n) for o,n in v] for k,v in R.items()},open("results1.json","w"))
print({k:all(o for o,_ in v) for k,v in R.items()})
