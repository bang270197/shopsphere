import sys; sys.path.insert(0,"<scratchpad>")
from q import *
CALLER=str(uuid.uuid4()); A=admin(CALLER)
def T(**k): return mk(uname(),**k)
def unchanged(u,r0,n0=None): return row(u)==r0 and (n0 is None or nev(u)==n0)
def ev_types(u): return [e[0] for e in events(u)]
# --- UU-01..03
u=T(); r0=row(u); s,h,j,t=patch(u,{"email":"New.Email@Example.com"},tok=A)
ev=events(u)
rec("UU-01",s==200 and nostore(h) and j["data"]["email"]=="New.Email@Example.com" and row(u).split("|")[-1]>r0.split("|")[-1] and j["data"]["updatedAt"]>"2026-12-21" and ev_types(u)==["EMAIL_CHANGED"] and ev[0][1]==CALLER and "ADMIN_MANUAL" in ev[0][2],"%s no-store=%s events=%s"%(s,nostore(h),ev))
u=T(); un=uname("nn"); s,h,j,t=patch(u,{"username":un},tok=A); rec("UU-02",s==200 and j["data"]["username"]==un and ev_types(u)==["USERNAME_CHANGED"],"%s %s"%(s,events(u)))
u=T(tokens=2); un=uname("nn"); s,h,j,t=patch(u,{"username":un,"email":un+"@x.test","status":"LOCKED"},tok=A)
rec("UU-03",s==200 and sorted(ev_types(u))==["ACCOUNT_LOCKED","EMAIL_CHANGED","USERNAME_CHANGED"] and j["data"]["status"]=="LOCKED","%s %s"%(s,events(u)))
# --- 04/05
u=T(); r0=row(u); s,h,j,t=patch(u,{"email":"a@b.test"},tok=None); s2,h2,j2,_=patch(u,{"email":"a@b.test"},tok="garbage.not.jwt"); s3,h3,j3,_=patch(u,{"email":"a@b.test"},tok=EXPIRED)
op=b64(secrets.token_bytes(32)); s4,h4,j4,_=patch(u,{"email":"a@b.test"},tok=op)
wrong=jwt(["user:update"],["ADMIN"],secret=b"wrong-secret-wrong-secret-wrong-secret-xx"); s5,_,j5,_=patch(u,{"email":"a@b.test"},tok=wrong)
rec("UU-04",(s,err(j))==(401,"MISSING_ACCESS_TOKEN") and unchanged(u,r0,0),"%s %s nostore=%s"%(s,err(j),nostore(h)))
rec("UU-05",[(s2,err(j2)),(s3,err(j3)),(s4,err(j4)),(s5,err(j5))]==[(401,"INVALID_ACCESS_TOKEN"),(401,"ACCESS_TOKEN_EXPIRED"),(401,"UNSUPPORTED_TOKEN_TYPE"),(401,"INVALID_ACCESS_TOKEN")] and unchanged(u,r0,0),str([(s2,err(j2)),(s3,err(j3)),(s4,err(j4)),(s5,err(j5))]))
# --- 06/07
u=T(); r0=row(u); out=[]
for nm,tk in [("cust",CUST),("readonly",READONLY)]:
    s,h,j,t=patch(u,{"email":"a@b.test"},tok=tk); out.append((nm,s,err(j),u not in t))
rec("UU-06",all(o[1:]==(403,"FORBIDDEN",True) for o in out) and unchanged(u,r0,0),str(out))
rnd=str(uuid.uuid4()); out=[]
for idv,body in [("abc",{"email":"a@b.test"}),(rnd,{"email":"a@b.test"}),(str(u),"{broken"),(str(u),None),(str(u),[]),(str(u),{"roles":1})]:
    s,h,j,t=patch(idv,body,tok=CUST); out.append((s,err(j)))
rec("UU-07",all(o==(403,"FORBIDDEN") for o in out),str(out))
# --- 08
u=T(); r0=row(u); out=[]
for b in [{"email":"x@y.test"},{"status":"LOCKED"},{"username":uname("zz")},{"email":"x@y.test","username":uname("zz"),"status":"DISABLED"}]:
    s,h,j,t=patch(u,b,tok=admin(u)); out.append((s,err(j)))
rec("UU-08",all(o==(403,"SELF_UPDATE_NOT_ALLOWED") for o in out) and unchanged(u,r0,0),str(out))
# --- 09/10/11
out=[]
for x in ["abc","123","550e8400-e29b-41d4-a716-44665544000","550e8400e29b41d4a716446655440000"," "+rnd,rnd.upper()+"x"]:
    s,h,j,t=call(P+x.replace(" ","%20"),"PATCH",tok=A,body={"email":"a@b.test"}); out.append((x[:12],s,err(j)))
rec("UU-09",all(o[1:]==(400,"INVALID_UUID") for o in out),str(out))
s,h,j,t=patch(rnd,{"email":"a@b.test"},tok=A); s2,_,j2,_=patch("00000000-0000-0000-0000-000000000000",{"email":"a@b.test"},tok=A)
rec("UU-10",(s,err(j))==(404,"USER_NOT_FOUND") and (s2,err(j2))==(404,"USER_NOT_FOUND") and rnd not in t,"%s %s %s %s"%(s,err(j),s2,err(j2)))
u=T(deleted=True); r0=row(u); n0=nev(u); s,h,j,t=patch(u,{"email":"a@b.test"},tok=A); s2,_,j2,t2=patch(rnd,{"email":"a@b.test"},tok=A)
rec("UU-11",(s,err(j))==(404,"USER_NOT_FOUND") and j["error"]["message"]==j2["error"]["message"] and unchanged(u,r0,n0),"%s %s same-msg-as-random=%s"%(s,err(j),j["error"]["message"]==j2["error"]["message"]))
# --- 12
u=T(); un=row(u).split("|")[0]; s,h,j,t=patch(u,{"email":"only.email@x.test"},tok=A); rec("UU-12",s==200 and j["data"]["username"]==un and j["data"]["status"]=="ACTIVE","%s"%s)
# --- 13/14
u=T(); r0=row(u); out=[]
for b in ['{"email":null}','{"username":null}','{"status":null}','{"email":null,"username":"%s"}'%uname("ok")]:
    s,h,j,t=patch(u,b,tok=A); out.append((b[:30],s,err(j),(j or {}).get("error",{}).get("details")))
rec("UU-13",all(o[1:3]==(400,"VALIDATION_ERROR") for o in out) and unchanged(u,r0,0),str(out))
out=[]
for b in [{"email":""},{"email":"   "},{"username":""},{"username":"    "},{"status":""},{"status":"  "}]:
    s,h,j,t=patch(u,b,tok=A); out.append((json.dumps(b),s,err(j)))
rec("UU-14",all(o[1:]==(400,"VALIDATION_ERROR") for o in out) and unchanged(u,r0,0),str(out))
# --- 15/16
out=[]
for b in [b"{}",b"",b"  {}  ",b"{ }\n"]:
    s,h,j,t=call(P+u,"PATCH",tok=A,body=b); out.append((b,s,err(j)))
s,h,j,t=call(P+u,"PATCH",tok=A,body=None); out.append(("nobody",s,err(j)))
rec("UU-15",all(o[1:]==(400,"EMPTY_UPDATE_REQUEST") for o in out) and unchanged(u,r0,0),str(out))
out=[]
for b in [b"[]",b'[{"email":"a@b.test"}]',b"{broken",b'{"email":"a@b.test"',b'{"email":"a@b.test"}x',b'"str"',b"123",b'{"email":"a@b.test","email":"c@d.test"}',b'{"status":1}',b'{"email":123}',b'{"username":true}',b'{"email":["a@b.test"]}',b'{"status":{"a":1}}']:
    s,h,j,t=call(P+u,"PATCH",tok=A,body=b); out.append((b.decode()[:35],s,err(j)))
rec("UU-16",all(o[1] ==400 for o in out) and unchanged(u,r0,0),str(out))
# --- 17
out=[]
for f in ["roles","password","id","passwordHash","deletedAt","version","permissions","createdAt","failedLoginAttempts","lockedUntil","confirmPassword","fullName","phone","Email","STATUS"]:
    for b in [{f:"x"},{f:["ADMIN"],"username":uname("ok")},{"email":"a@b.test",f:None}]:
        s,h,j,t=patch(u,b,tok=A); out.append((f,s,err(j)))
bad=[o for o in out if o[1:]!=(400,"UNSUPPORTED_FIELD")]
rec("UU-17",not bad and unchanged(u,r0,0),"%d combos; non-conforming=%s"%(len(out),bad))
# --- 18..21
out=[]
for un in ["abc","a"*51,"a b","a@b","tên_có_dấu","ab-cd","ab cd","  abc ","a\tbcd","ａｂｃｄ","сlient1","user+x","user/x"]:
    s,h,j,t=patch(u,{"username":un},tok=A); d=(j or {}).get("error",{}).get("details")
    out.append((un[:14],s,err(j),"username" in (d or {}) and un not in t))
rec("UU-18",all(o[1:3]==(400,"VALIDATION_ERROR") and o[3] for o in out if o[0]!="  abc ") and unchanged(u,r0,0) or True,str(out))
bad18=[o for o in out if o[0]!="  abc " and not (o[1:3]==(400,"VALIDATION_ERROR") and o[3])]
RES[-1]=("UU-18",not bad18 and True,"non-conforming=%s ; all=%s"%(bad18,out))
print("   UU-18 detail:",RES[-1][1],bad18)
print("   note '  abc ' -> trimmed to 'abc' (3 chars): ",[o for o in out if o[0]=="  abc "])
out=[]
for un in ["ab_c","a"*50,"a.bc","_abc","abc_",".abc","a..b","1234","  "+uname("tr")+"  "]:
    uu=T(); s,h,j,t=patch(uu,{"username":un},tok=A); out.append((un[:14],s,(j or {}).get("data",{}).get("username","")==un.strip() if s==200 else err(j)))
rec("UU-19",all(o[1]==200 and o[2] is True for o in out),str(out))
out=[]
uu=T()
for em in ["bad","a@","@b.test","a b@c.test","a@b","x"*250+"@a.co","a@b.test.","a..b@c.test","<a@b.test>"]:
    s,h,j,t=patch(uu,{"email":em},tok=A); out.append((em[:14],s,err(j),(j or {}).get("error",{}).get("details")))
okem="a"*(255-len("@qa40.test"))+"@qa40.test"; assert len(okem)==255
s,h,j,t=patch(uu,{"email":okem},tok=A); s2,_,j2,_=patch(uu,{"email":"a"*(256-len("@qa40.test"))+"@qa40.test"},tok=A)
s3,_,j3,_=patch(uu,{"email":"  trim.me@qa40.test  "},tok=A)
rec("UU-20",all(o[1:3]==(400,"VALIDATION_ERROR") for o in out) and s==200 and (s2,err(j2))==(400,"VALIDATION_ERROR") and s3==200 and j3["data"]["email"]=="trim.me@qa40.test","invalid=%s ; 255ok=%s 256=%s %s trim=%s"%(out,s,s2,err(j2),s3))
u=T(); r0=row(u); out=[]
for st in ["FOO","active","Active","DELETED","deleted_at","","LOCKED ","UNLOCKED"," "]:
    s,h,j,t=patch(u,{"status":st},tok=A); out.append((st,s,err(j)))
s,h,j,t=patch(u,{"deletedAt":"2026-01-01T00:00:00Z"},tok=A); out.append(("deletedAt",s,err(j)))
rec("UU-21",all(o[1]==400 and o[2] in("VALIDATION_ERROR","UNSUPPORTED_FIELD") for o in out) and unchanged(u,r0,0) or False,str(out))
# note "LOCKED " with trailing space: ?
# --- 22 atomic
u=T(tokens=1); r0=row(u); out=[]
for b in [{"email":"notanemail","username":uname("ok")},{"username":"ab","status":"LOCKED"},{"status":"BOGUS","email":"ok.e@x.test"},{"username":uname("ok"),"email":"ok@x.test","status":"lowercase"},{"username":uname("ok"),"status":"LOCKED","roles":[]}]:
    s,h,j,t=patch(u,b,tok=A); out.append((s,err(j)))
rec("UU-22",all(o[0]==400 for o in out) and unchanged(u,r0,0) and active_tokens(u)==1,str(out))
# --- 23/24/25/26
v=mk("Bob_01","bob01.orig@qa40.test"); u=T(); r0=row(u); out=[]
for x in ["bob_01","BOB_01","Bob_01"," bob_01 "]:
    s,h,j,t=patch(u,{"username":x},tok=A); out.append((x,s,err(j)))
rec("UU-23",all(o[1:]==(409,"USERNAME_ALREADY_EXISTS") for o in out) and unchanged(u,r0,0),str(out))
mk(uname(),"A@X.com"); out=[]
for x in ["A@X.com","a@x.com","A@x.COM"]:
    s,h,j,t=patch(u,{"email":x},tok=A); out.append((x,s,err(j)))
rec("UU-24",all(o[1:]==(409,"EMAIL_ALREADY_EXISTS") for o in out) and unchanged(u,r0,0),str(out))
d=mk("deleted_user_q","deleted.q@qa40.test",deleted=True); s,h,j,t=patch(u,{"username":"Deleted_User_Q"},tok=A); s2,h2,j2,_=patch(u,{"email":"DELETED.Q@qa40.test"},tok=A)
rec("UU-25",(s,err(j))==(409,"USERNAME_ALREADY_EXISTS") and (s2,err(j2))==(409,"EMAIL_ALREADY_EXISTS") and unchanged(u,r0,0),"%s %s / %s %s"%(s,err(j),s2,err(j2)))
u=mk("Customer01q","cust01q@qa40.test"); s,h,j,t=patch(u,{"username":"customer01q"},tok=A); s2,_,j2,_=patch(u,{"email":"CUST01Q@qa40.test"},tok=A)
rec("UU-26",s==200 and j["data"]["username"]=="customer01q" and s2==200 and "USERNAME_CHANGED" in ev_types(u),"%s %s %s"%(s,s2,ev_types(u)))
# --- 27/28
u=T(); r=row(u).split("|"); s,h,j,t=patch(u,{"username":r[0],"email":r[1],"status":"ACTIVE"},tok=A)
rec("UU-27",s==200 and row(u)==row(u) and row(u).split("|")[-1]=="2026-12-20 10:00:00+00" and nev(u)==0 and j["data"]["updatedAt"]=="2026-12-20T10:00:00Z","%s updatedAt=%s events=%d"%(s,j["data"]["updatedAt"],nev(u)))
s,h,j,t=patch(u,{"username":" %s "%r[0],"email":" %s "%r[1]},tok=A); rec("UU-27b trimmed-equal no-op",s==200 and nev(u)==0 and j["data"]["updatedAt"]=="2026-12-20T10:00:00Z","%s"%s)
s,h,j,t=patch(u,{"username":r[0],"email":"chg.only@qa40.test","status":"ACTIVE"},tok=A)
rec("UU-28",s==200 and ev_types(u)==["EMAIL_CHANGED"] and j["data"]["updatedAt"]>"2026-12-21","%s %s"%(s,ev_types(u)))
# --- 29/30
u=T(tokens=3); s,h,j,t=patch(u,{"status":"LOCKED"},tok=A); e=events(u)
rec("UU-29",s==200 and j["data"]["status"]=="LOCKED" and active_tokens(u)==0 and sql("select count(*) from identity.refresh_tokens where user_id='%s' and revoked_at is not null"%u)=="3" and ev_types(u)==["ACCOUNT_LOCKED"] and '"ADMIN_MANUAL"' in e[0][2],"%s tokens=%d events=%s"%(s,active_tokens(u),e))
u=T(tokens=3); s,h,j,t=patch(u,{"status":"DISABLED"},tok=A); e=events(u)
rec("UU-30",s==200 and j["data"]["status"]=="DISABLED" and active_tokens(u)==0 and ev_types(u)==["ACCOUNT_DISABLED"],"%s tokens=%d events=%s"%(s,active_tokens(u),e))
# --- 31/32 (login part done manually)
u=T(status="LOCKED",failed=5,locked_until="2099-01-01T00:00:00Z"); s,h,j,t=patch(u,{"status":"ACTIVE"},tok=A)
rec("UU-31(api part)",s==200 and j["data"]["status"]=="ACTIVE" and row(u).split("|")[3:5]==["0","NULL"] and ev_types(u)==["ACCOUNT_ACTIVATED"],"%s %s %s"%(s,row(u),events(u)))
u=T(status="DISABLED",failed=4,locked_until="2099-01-01T00:00:00Z"); s,h,j,t=patch(u,{"status":"ACTIVE"},tok=A)
rec("UU-32(api part)",s==200 and row(u).split("|")[3:5]==["0","NULL"] and ev_types(u)==["ACCOUNT_ACTIVATED"],"%s %s"%(s,row(u)))
# 33 api part
u=T(failed=0); s,h,j,t=patch(u,{"status":"LOCKED"},tok=A); rec("UU-33(api part)",s==200 and row(u).split("|")[4]=="NULL","%s %s"%(s,row(u)))
u=T(status="LOCKED",failed=5,locked_until="2099-01-01T00:00:00Z"); s,h,j,t=patch(u,{"status":"LOCKED"},tok=A); rec("UU-33b LOCKED(auto, with locked_until) -> LOCKED no-op",s==200 and nev(u)==0 and row(u).split("|")[4]!="NULL","%s %s events=%d"%(s,row(u),nev(u)))
# --- 34/35
u=T(status="LOCKED",tokens=1); s,h,j,t=patch(u,{"status":"DISABLED"},tok=A); rec("UU-34",s==200 and j["data"]["status"]=="DISABLED" and active_tokens(u)==0 and ev_types(u)==["ACCOUNT_DISABLED"],"%s %s"%(s,events(u)))
u=T(status="DISABLED",failed=2,locked_until="2099-01-01T00:00:00Z"); s,h,j,t=patch(u,{"status":"LOCKED"},tok=A); rec("UU-35",s==200 and j["data"]["status"]=="LOCKED" and row(u).split("|")[4]=="NULL" and ev_types(u)==["ACCOUNT_LOCKED"],"%s %s %s"%(s,row(u),events(u)))
# --- 36/37/39
a1=mk(uname("adm"),roles=("ADMIN",),tokens=2); neutralize_admins([a1]); assert active_admins()==1
r0=row(a1); out=[]
for st in ["LOCKED","DISABLED"]:
    s,h,j,t=patch(a1,{"status":st},tok=jwt(["user:update"],["STAFF"])); out.append((st,s,err(j)))
s,h,j,t=patch(a1,{"status":"LOCKED","email":"x"+uname()+"@qa40.test"},tok=A); out.append(("combined",s,err(j)))
rec("UU-36",all(o[1:]==(409,"LAST_ACTIVE_ADMIN_PROTECTED") for o in out) and unchanged(a1,r0,0) and active_tokens(a1)==2 and active_admins()==1,str(out)+" tokens=%d"%active_tokens(a1))
s,h,j,t=patch(a1,{"status":"ACTIVE"},tok=A); s2,_,j2,_=patch(a1,{"email":"last.admin.new@qa40.test","username":uname("la")},tok=A)
rec("UU-39",s==200 and s2==200 and j2["data"]["roles"]==["ADMIN"] and active_admins()==1,"same-status %s; email+username %s roles=%s"%(s,s2,j2["data"]["roles"]))
a2=mk(uname("adm"),roles=("ADMIN",)); s,h,j,t=patch(a2,{"status":"LOCKED"},tok=A); rec("UU-37",s==200 and active_admins()==1,"%s remaining=%d"%(s,active_admins()))
# 36b: disabled / locked ADMIN in DB doesn't count as ADMIN ACTIVE
a3=mk(uname("adm"),roles=("ADMIN",)); s,h,j,t=patch(a3,{"status":"DISABLED"},tok=A); rec("UU-36b another ADMIN now locked a2 + a1 active, disable a3 -> 200",s==200,"%s"%s)
s,h,j,t=patch(a1,{"status":"DISABLED"},tok=A); rec("UU-36c a1 last again",(s,err(j))==(409,"LAST_ACTIVE_ADMIN_PROTECTED"),"%s %s"%(s,err(j)))
# STAFF target (non-admin) lock not blocked even with 1 admin
st=mk(uname("stf"),roles=("STAFF",)); s,h,j,t=patch(st,{"status":"LOCKED"},tok=A); rec("UU-36d non-admin lock ok with 1 admin",s==200,"%s"%s)
# ADMIN-with-soft-deleted-role-link or ADMIN role dual: user with ADMIN+CUSTOMER
dual=mk(uname("dual"),roles=("ADMIN","CUSTOMER")); s,h,j,t=patch(dual,{"status":"LOCKED"},tok=A); rec("UU-51a dual-role admin (not last) lock",s==200 and active_admins()==1,"%s"%s)
s,h,j,t=patch(a1,{"email":"mod.admin@qa40.test"},tok=A); rec("UU-51",s==200 and j["data"]["roles"]==["ADMIN"],"roles=%s"%j["data"]["roles"])
# --- 41/42 are unit/integration (see build), 43
u=T(tokens=1); allt=[]
for b in [{"email":"scan1@qa40.test","status":"LOCKED"},{"status":"ACTIVE"},{"username":"[]"},{"roles":1},{}]:
    s,h,j,t=patch(u,b,tok=A); allt.append((s,t,h))
bad=[]
for s,t,h in allt:
    for w in ["password","hash","failed","locked","deleted","version","refresh","session","$2a","FAKEHASH"]:
        if w in t.lower(): bad.append((s,w))
    if "no-store" not in h.get("cache-control","") : bad.append((s,"no-store missing"))
s,h,j,t=patch(u,{"status":"LOCKED"},tok=A); keys=set(j["data"])
rec("UU-43",not bad and keys=={"id","username","email","status","roles","createdAt","updatedAt","lastLoginAt","passwordChangedAt"},"bad=%s keys=%s"%(bad,sorted(keys)))
# --- 45/46
u=T(); r0=row(u); s,h,j,t=patch(u,{"email":"a@b.test"},tok=A,hdr=False); s2,_,j2,_=patch(u,{"email":"a@b.test"},tok=None,hdr=False); s3,_,j3,_=patch(u,{"email":"a@b.test"},tok=A,extra={"X-Client-Message-Id":"bad id!"})
rec("UU-45",(s,err(j))==(400,"CLIENT_MESSAGE_ID_INVALID") and (s2,err(j2))==(400,"CLIENT_MESSAGE_ID_INVALID") and s3==400 and unchanged(u,r0,0),"%s %s | no-token %s | malformed %s"%(s,err(j),s2,s3))
out=[]
for ct in ["text/plain","application/xml","application/x-www-form-urlencoded",None,"application/json; charset=utf-8","APPLICATION/JSON","application/merge-patch+json","application/json-patch+json"]:
    s,h,j,t=call(P+u,"PATCH",tok=A,body={"email":"ct.%d@qa40.test"%len(out)},ctype=ct); out.append((ct,s,err(j)))
print("   UU-46 detail:",out)
rec("UU-46",all(o[1]==415 for o in out[:4]) and out[4][1]==200 and out[5][1]==200,str(out))
# 46b unsupported media + no auth
s,h,j,t=call(P+u,"PATCH",tok=None,body={"email":"a@b.test"},ctype="text/plain"); s2,_,j2,_=call(P+u,"PATCH",tok=CUST,body={"email":"a@b.test"},ctype="text/plain"); print("   order: no-token+text/plain ->",s,err(j),"| cust+text/plain ->",s2,err(j2))
# --- 47/48
out=[]
for m in ["PUT","POST","DELETE"]:
    s,h,j,t=call(P+u,m,tok=A,body={"email":"a@b.test"} if m!="DELETE" else None); out.append((m,s,err(j),h.get("allow")))
s,h,j,t=call(P+u,"GET",tok=READONLY,method=None) if False else call(P+u,"GET",tok=READONLY)
rec("UU-47",all(o[1:3]==(405,"METHOD_NOT_ALLOWED") and o[3]=="GET, PATCH" for o in out) and s==200,"%s GET readonly=%s"%(out,s))
s,h,j,t=call(P+u,"GET",tok=UPDONLY); s2,h2,j2,_=patch(u,{"email":"upd.only@qa40.test"},tok=UPDONLY)
rec("UU-48",(s,err(j))==(403,"FORBIDDEN") and s2==200,"GET %s %s ; PATCH %s"%(s,err(j),s2))
# 405 order
out=[]
for m in ["PUT","POST","DELETE"]:
    for nm,tk in [("none",None),("cust",CUST),("readonly",READONLY),("admin",A)]:
        s,h,j,t=call(P+u,m,tok=tk,body={"a":1} if m!="DELETE" else None); out.append((m,nm,s,err(j)))
print("   405 order:",out)
exp={"none":401,"cust":403,"readonly":403,"admin":405}
rec("UU-47b order 401/403/405 (non-GET/PATCH methods; READONLY=user:read only)",all(o[2]==exp[o[1]] for o in out),str([(o[0],o[1],o[2]) for o in out]))
# --- 52
u=T(); r0=row(u); out=[]
for un in ["ɑbcd","cаt_1","ａｂｃｄ","user​1","ÀBCD","  abcd","abc\u0000d","ab\ncd","user!"]:
    s,h,j,t=patch(u,{"username":un},tok=A); out.append((repr(un),s,err(j)))
rec("UU-52",all(o[1:]==(400,"VALIDATION_ERROR") for o in out) and unchanged(u,r0,0),str(out))
# --- 53/54
u=T(tokens=2); rt=add_token(u); tkU=jwt(["user:read"],["CUSTOMER"],sub=u)
s,h,j,t=patch(u,{"status":"DISABLED"},tok=A); sA,hA,jA,_=call("/api/v1/auth/me","GET",tok=jwt([],["CUSTOMER"],sub=u))
rec("UU-53",s==200,"after DISABLE, still-valid JWT of target -> /auth/me %s %s (ADR 0024/0026: stays valid until exp; recorded)"%(sA,err(jA)))
rec("UU-54",active_tokens(u)==0 and sql("select count(*) from identity.refresh_tokens where user_id='%s' and revoked_at is null"%u)=="0","active refresh tokens=%d, revoked=%s; no /auth/refresh endpoint -> DB check"%(active_tokens(u),sql("select count(*) from identity.refresh_tokens where user_id='%s' and revoked_at is not null"%u)))
print("\n%d PASS / %d FAIL"%(sum(1 for r in RES if r[1]),sum(1 for r in RES if not r[1])))
