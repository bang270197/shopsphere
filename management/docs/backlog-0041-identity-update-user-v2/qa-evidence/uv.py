import sys; sys.path.insert(0,".")
from q import *
CALLER=str(uuid.uuid4()); A=admin(CALLER)
def T(**k): return mk(uname(),**k)
def evt(u): return [e[0] for e in events(u)]
KEYS={"id","username","email","status","updatedAt","revokedSessions"}
BAD_KEYS=["roles","createdAt","lastLoginAt","passwordChangedAt","password","passwordHash","hash","failedLoginAttempts","lockedUntil","deletedAt","version","token","refreshToken","sessions","phone","fullName"]
def dkeys(j): return set(j["data"]) if j and isinstance(j.get("data"),dict) else set()
# ---------- UV-01 / 02
u=T(); r0=row(u); s,h,j,t=patch(u,{"email":"uv01.new@qa41.test"},tok=A)
rec("UV-01",s==200 and dkeys(j)==KEYS and j["data"]["revokedSessions"]==0 and isinstance(j["data"]["revokedSessions"],int) and j["data"]["email"]=="uv01.new@qa41.test" and j["data"]["id"]==u and evt(u)==["EMAIL_CHANGED"] and set(j)=={"success","data","timestamp"},"%s keys=%s rs=%s top=%s"%(s,sorted(dkeys(j)),j["data"]["revokedSessions"],sorted(j)))
bodies=[]
u2=T(tokens=2)
for b in [{"email":"uv02a@qa41.test"},{"status":"LOCKED"},{"status":"ACTIVE"},{"username":uname("u2")},{"email":"uv02a@qa41.test"}]:
    bodies.append(patch(u2,b,tok=A))
bad=[]
for s,h,j,t in bodies:
    if s!=200: bad.append((s,"status"))
    if dkeys(j)!=KEYS: bad.append((s,"keys",sorted(dkeys(j))))
    if not nostore(h): bad.append((s,"no-store"))
    for k in BAD_KEYS:
        if ('"%s"'%k) in t: bad.append((s,k))
    for w in ["$2a","FAKEHASH","Bearer","eyJ"]:
        if w in t: bad.append((s,w))
rec("UV-02",not bad,"5 responses; cache-control=%s; bad=%s"%(bodies[0][1].get("cache-control"),bad))
# ---------- UV-03..09
u=T(tokens=3); s,h,j,t=patch(u,{"status":"LOCKED"},tok=A); e=events(u)
rec("UV-03",s==200 and j["data"]["status"]=="LOCKED" and j["data"]["revokedSessions"]==3 and tokrows(u)=="0|3|3" and evt(u)==["ACCOUNT_LOCKED"] and '"revokedSessions": 3' in e[0][2].replace('":3','": 3'),"%s rs=%s tokens(active|revoked|total)=%s event=%s"%(s,j["data"]["revokedSessions"],tokrows(u),e))
u=T(); add_token_ex(u);add_token_ex(u);add_token_ex(u,revoked=True); s,h,j,t=patch(u,{"status":"DISABLED"},tok=A)
rec("UV-04a (2 active + 1 revoked)",s==200 and j["data"]["revokedSessions"]==2 and tokrows(u)=="0|3|3","%s rs=%s tokens=%s"%(s,j["data"]["revokedSessions"],tokrows(u)))
u=T(); add_token_ex(u);add_token_ex(u);add_token_ex(u,expired=True); s,h,j,t=patch(u,{"status":"DISABLED"},tok=A)
rec("UV-04b (2 active + 1 expired-not-revoked)",s==200 and j["data"]["revokedSessions"]==2,"%s rs=%s tokens(active|revoked|total)=%s  (expired token revoked in DB? see counts)"%(s,j["data"]["revokedSessions"],tokrows(u)))
u=T(status="LOCKED"); s,h,j,t=patch(u,{"status":"DISABLED"},tok=A); rec("UV-05",s==200 and j["data"]["revokedSessions"]==0 and j["data"]["status"]=="DISABLED","%s rs=%s"%(s,j["data"]["revokedSessions"]))
u=T(tokens=3); out=[]
for b in [{"username":uname("u6")},{"email":"uv06@qa41.test"},{"username":uname("u6"),"email":"uv06b@qa41.test"},{"status":"ACTIVE","email":"uv06c@qa41.test"}]:
    s,h,j,t=patch(u,b,tok=A); out.append((s,j["data"]["revokedSessions"],tokrows(u)))
rec("UV-06",all(o==(200,0,"3|0|3") for o in out),str(out))
out=[]
for st0 in ["LOCKED","DISABLED"]:
    u=T(status=st0,failed=3); add_token_ex(u)  # stray ACTIVE token on an inactive account
    s,h,j,t=patch(u,{"status":"ACTIVE"},tok=A); out.append((st0,s,j["data"]["revokedSessions"],j["data"]["status"],tokrows(u)))
    u=T(status=st0)
    s,h,j,t=patch(u,{"status":"ACTIVE"},tok=A); out.append((st0,"no-token",s,j["data"]["revokedSessions"]))
rec("UV-07",all(o[1]==200 and o[2]==0 for o in out[0::2]) and all(o[2]==200 and o[3]==0 for o in out[1::2]) and all(o[4]=="1|0|1" for o in out[0::2]),str(out))
# 08 no-op
u=T(tokens=3); r=row(u).split("|"); s,h,j,t=patch(u,{"username":r[0],"email":r[1],"status":"ACTIVE"},tok=A)
ok1=s==200 and j["data"]["revokedSessions"]==0 and j["data"]["updatedAt"]=="2026-12-20T10:00:00Z" and nev(u)==0 and tokrows(u)=="3|0|3"
u=T(status="LOCKED"); add_token_ex(u); s2,h,j2,t=patch(u,{"status":"LOCKED"},tok=A)
ok2=s2==200 and j2["data"]["revokedSessions"]==0 and nev(u)==0 and tokrows(u)=="1|0|1" and j2["data"]["updatedAt"]=="2026-12-20T10:00:00Z"
rec("UV-08",ok1 and ok2,"active no-op: %s rs=%s updatedAt=%s events=%d tokens=%s ; LOCKED+stray token no-op: %s rs=%s tokens=%s events=%d"%(s,j["data"]["revokedSessions"],j["data"]["updatedAt"],nev(u),"3|0|3" if ok1 else "?",s2,j2["data"]["revokedSessions"],tokrows(u),nev(u)))
u=T(tokens=2); r0=row(u); s,h,j,t=patch(u,{"email":"uv09@qa41.test","status":"LOCKED"},tok=A)
rec("UV-09",s==200 and j["data"]["revokedSessions"]==2 and j["data"]["updatedAt"]>"2026-12-21" and sorted(evt(u))==["ACCOUNT_LOCKED","EMAIL_CHANGED"] and tokrows(u)=="0|2|2","%s rs=%s %s tokens=%s"%(s,j["data"]["revokedSessions"],evt(u),tokrows(u)))
# ---------- UV-10/11 empty bodies
u=T(); r0=row(u); out=[]
for nm,b in [("{}",b"{}"),("empty",b""),("spaces",b"   "),("newline",b"\n\r\n"),("{ }",b"{ }"),("[]",b"[]"),("null",b"null"),("broken",b"{broken"),("nobody",None),("tab",b"\t")]:
    s,h,j,t=call(P+u,"PATCH",tok=A,body=b); out.append((nm,s,err(j)))
rec("UV-10",all(o[1:]==(400,"INVALID_REQUEST") for o in out if o[0] in("{}","{ }")) ,str(out))
rec("UV-11",all(o[1:]==(400,"INVALID_REQUEST") for o in out if o[0] in("empty","spaces","newline","nobody","tab")),str([o for o in out if o[0] in("empty","spaces","newline","nobody","tab")]))
rec("UV-11b `[]`/`null`/broken JSON -> INVALID_REQUEST, data unchanged",all(o[1:]==(400,"INVALID_REQUEST") for o in out if o[0] in("[]","null","broken")) and row(u)==r0 and nev(u)==0,str([o for o in out if o[0] in("[]","null","broken")]))
# ---------- UV-13 self first
me=T(); r0=row(me); out=[]
for nm,b in [("{}",b"{}"),("empty",b""),("FOO",b'{"status":"FOO"}'),("roles",b'{"roles":["ADMIN"]}'),("[]",b"[]"),("null",b"null"),("broken",b"{x"),("email-bad",b'{"email":"nope"}'),("valid",b'{"email":"self@qa41.test"}'),("nobody",None),("unsupported+valid",b'{"roles":1,"email":"s@q.test"}')]:
    s,h,j,t=call(P+me,"PATCH",tok=admin(me),body=b); out.append((nm,s,err(j)))
rec("UV-13",all(o[1:]==(403,"SELF_UPDATE_NOT_ALLOWED") for o in out) and row(me)==r0 and nev(me)==0,str(out))
# ---------- UV-14 unknown + bad
rnd=str(uuid.uuid4()); out=[]
for nm,b in [("{}",b"{}"),("empty",b""),("FOO",b'{"status":"FOO"}'),("roles",b'{"roles":1}'),("[]",b"[]"),("null",b"null"),("broken",b"{x"),("email-bad",b'{"email":"nope"}'),("nobody",None),("valid",b'{"email":"a@b.test"}')]:
    s,h,j,t=call(P+rnd,"PATCH",tok=A,body=b); out.append((nm,s,err(j),rnd not in t))
rec("UV-14",all(o[1:]==(404,"USER_NOT_FOUND",True) for o in out),str(out))
# also all-zero UUID and uppercase
s,_,j,_=call(P+"00000000-0000-0000-0000-000000000000","PATCH",tok=A,body=b"{}"); s2,_,j2,_=call(P+rnd.upper(),"PATCH",tok=A,body=b"{}")
rec("UV-14b zero-UUID/uppercase + `{}`",(s,err(j))==(404,"USER_NOT_FOUND") and (s2,err(j2))==(404,"USER_NOT_FOUND"),"%s %s / %s %s"%(s,err(j),s2,err(j2)))
# ---------- UV-15 soft-deleted
d=T(deleted=True,tokens=1); r0=row(d); out=[]
for nm,b in [("{}",b"{}"),("empty",b""),("FOO",b'{"status":"FOO"}'),("roles",b'{"roles":1}'),("broken",b"{x"),("valid",b'{"status":"LOCKED"}'),("nobody",None)]:
    s,h,j,t=call(P+d,"PATCH",tok=A,body=b); out.append((nm,s,err(j)))
rec("UV-15",all(o[1:]==(404,"USER_NOT_FOUND") for o in out) and row(d)==r0 and nev(d)==0 and active_tokens(d)==1,str(out))
# ---------- UV-16 other existing user + bad bodies
u=T(tokens=1); r0=row(u); out=[]
cases=[("{}",b"{}","INVALID_REQUEST"),("empty",b"","INVALID_REQUEST"),("nobody",None,"INVALID_REQUEST"),("null",b"null","INVALID_REQUEST"),("[]",b"[]","INVALID_REQUEST"),("broken",b"{x","INVALID_REQUEST"),
 ("roles",b'{"roles":["ADMIN"]}',"UNSUPPORTED_FIELD"),("password",b'{"password":"x"}',"UNSUPPORTED_FIELD"),("email-bad",b'{"email":"nope"}',"VALIDATION_ERROR"),("email-null",b'{"email":null}',"VALIDATION_ERROR"),
 ("status-FOO",b'{"status":"FOO"}',"VALIDATION_ERROR"),("username-short",b'{"username":"abc"}',"VALIDATION_ERROR"),("status-int",b'{"status":1}',"VALIDATION_ERROR"),("valid+unsupported",b'{"email":"v16@qa41.test","roles":1}',"UNSUPPORTED_FIELD"),("atomic",b'{"username":"%s","email":"bad"}'%uname("x16").encode(),"VALIDATION_ERROR")]
for nm,b,exp in cases:
    s,h,j,t=call(P+u,"PATCH",tok=A,body=b); out.append((nm,s,err(j),exp))
rec("UV-16",all(o[1]==400 and o[2]==o[3] for o in out) and row(u)==r0 and nev(u)==0 and active_tokens(u)==1,str([(o[0],o[1],o[2]) for o in out]))
# ---------- UV-17 CUSTOMER / user:read only
me=T(); out=[]
for nm,tk in [("CUSTOMER",CUST),("read-only",READONLY),("CUSTOMER-with-sub-self",jwt(["product:read"],["CUSTOMER"],sub=me)),("no-perms",jwt([],["ADMIN"]))]:
    for idv,b in [("abc",b'{"status":"FOO"}'),(rnd,b'{"status":"FOO"}'),(me,b'{"status":"FOO"}'),(u,b"{}"),(u,None),("abc",b"{broken"),("",None)]:
        s,h,j,t=call(P+idv,"PATCH",tok=tk,body=b); out.append((nm,idv[:8],s,err(j)))
bad=[o for o in out if o[2:]!=(403,"FORBIDDEN") and not (o[1]=="" )]
rec("UV-17",not bad,"%d combos; non-conforming=%s"%(len(out),bad))
# ---------- UV-18 invalid uuid + bad body
out=[]
for idv in ["abc","123","550e8400-e29b-41d4-a716-44665544000","550e8400e29b41d4a716446655440000","%20"+rnd,rnd+"x","not-a-uuid-at-all"]:
    for nm,b in [("FOO",b'{"status":"FOO"}'),("{}",b"{}"),("nobody",None),("valid",b'{"email":"a@b.test"}'),("broken",b"{x")]:
        s,h,j,t=call(P+idv,"PATCH",tok=A,body=b); out.append((idv[:10],nm,s,err(j)))
rec("UV-18",all(o[2:]==(400,"INVALID_UUID") for o in out),"%d combos; non-conforming=%s"%(len(out),[o for o in out if o[2:]!=(400,"INVALID_UUID")]))
# ---------- UV-19 401
u=T(); r0=row(u); out=[]
for nm,tk in [("none",None),("garbage","garbage.not.jwt"),("expired",EXPIRED),("opaque-43",b64(secrets.token_bytes(32))),("wrong-sig",jwt(["user:update"],["ADMIN"],secret=b"wrong-secret-wrong-secret-wrong-secret-xx"))]:
    for idv,b in [(u,b'{"email":"a@b.test"}'),("abc",b'{"x":1}'),(rnd,b"{}"),(u,None)]:
        s,h,j,t=call(P+idv,"PATCH",tok=tk,body=b); out.append((nm,s,err(j)))
exp={"none":"MISSING_ACCESS_TOKEN","garbage":"INVALID_ACCESS_TOKEN","expired":"ACCESS_TOKEN_EXPIRED","opaque-43":"UNSUPPORTED_TOKEN_TYPE","wrong-sig":"INVALID_ACCESS_TOKEN"}
rec("UV-19",all(o[1]==401 and o[2]==exp[o[0]] for o in out) and row(u)==r0 and nev(u)==0,str(sorted(set(out))))
# ---------- UV-20 STAFF with user:update
u=T(tokens=2); stf=jwt(["user:update"],["STAFF"]); s,h,j,t=patch(u,{"status":"LOCKED"},tok=stf)
u2=T(); s2,h,j2,t=patch(u2,{"email":"stf@qa41.test"},tok=jwt(["user:update"],[])); s3,_,j3,_=patch(u2,{"email":"stf2@qa41.test"},tok=jwt(["user:update"],["CUSTOMER"]))
rec("UV-20",s==200 and j["data"]["revokedSessions"]==2 and s2==200 and s3==200,"STAFF %s rs=%s ; roles=[] %s ; CUSTOMER role %s"%(s,j["data"]["revokedSessions"],s2,s3))
# ---------- UV-21 admin locks admin
a,b=[mk(uname("ad"),roles=("ADMIN",),tokens=n) for n in (1,4)]; neutralize_admins([a,b])
s,h,j,t=patch(b,{"status":"LOCKED"},tok=admin(a)); rec("UV-21",s==200 and j["data"]["revokedSessions"]==4 and active_admins()==1,"%s rs=%s activeAdmins=%d"%(s,j["data"]["revokedSessions"],active_admins()))
# ---------- UV-22 last admin
sql("update identity.users set status='ACTIVE' where id='%s'"%b); neutralize_admins([a]); assert active_admins()==1
r0=row(a); out=[]
for st in ["LOCKED","DISABLED"]:
    s,h,j,t=patch(a,{"status":st},tok=jwt(["user:update"],["STAFF"])); out.append((st,s,err(j),"revokedSessions" in t))
s,h,j,t=patch(a,{"status":"LOCKED","email":"la@qa41.test"},tok=A); out.append(("combo",s,err(j),"revokedSessions" in t))
rec("UV-22",all(o[1:3]==(409,"LAST_ACTIVE_ADMIN_PROTECTED") and not o[3] for o in out) and row(a)==r0 and active_tokens(a)==1 and nev(a)==0 and active_admins()==1,"%s tokens=%d events=%d"%(out,active_tokens(a),nev(a)))
# ---------- UV-23 race revokedSessions
def race(n_threads,ntok,mix=False,rounds=15,fam=False):
    bad=[]; dist=Counter()
    for r in range(rounds):
        u=T()
        f=str(uuid.uuid4()) if fam else None
        for _ in range(ntok): add_token_ex(u,family=f)
        if mix: jobs=[(lambda st=("LOCKED" if i%2 else "DISABLED"): patch(u,{"status":st},tok=admin(str(uuid.uuid4()))))for i in range(n_threads)]
        else: jobs=[(lambda: patch(u,{"status":"LOCKED"},tok=admin(str(uuid.uuid4())))) for i in range(n_threads)]
        res=par(jobs); tot=sum(x[2]["data"]["revokedSessions"] for x in res if x[0]==200)
        n200=sum(1 for x in res if x[0]==200); dist[(n200,tot,tuple(sorted(x[2]["data"]["revokedSessions"] for x in res if x[0]==200)) if False else tot)]+=1
        ev=sql("select count(*) from identity.user_security_events where user_id='%s' and event_type in ('ACCOUNT_LOCKED','ACCOUNT_DISABLED')"%u)
        evtot=sql("select coalesce(sum((metadata->>'revokedSessions')::int),0) from identity.user_security_events where user_id='%s' and event_type in ('ACCOUNT_LOCKED','ACCOUNT_DISABLED')"%u)
        if n200!=n_threads or tot!=ntok or tokrows(u)!="0|%d|%d"%(ntok,ntok) or int(evtot)!=ntok: bad.append((r,[sig(x) for x in res],tot,tokrows(u),ev,evtot))
    return bad,dist
for nt,ntok,mix,fam in [(2,3,False,False),(3,3,False,False),(8,3,False,False),(16,3,False,False),(6,3,True,False),(8,5,False,True)]:
    bad,dist=race(nt,ntok,mix,fam=fam)
    rec("UV-23 race x%d threads, %d tokens, mix=%s, one-family=%s (15 rounds)"%(nt,ntok,mix,fam),not bad,"bad=%s dist(n200,total)=%s"%(bad[:2],dict(dist)))
# race token distribution: exactly one request carries 3 (non-mix, 3 tokens)
u=T(tokens=3); res=par([(lambda: patch(u,{"status":"LOCKED"},tok=admin(str(uuid.uuid4())))) for i in range(5)]); vals=sorted(x[2]["data"]["revokedSessions"] for x in res)
rec("UV-23b one request =3, others =0",vals==[0,0,0,0,3],str(vals))
# ---------- UV-26 GET after PATCH
u=T(tokens=1); s,h,j,t=patch(u,{"email":"uv26@qa41.test","status":"LOCKED"},tok=A); g=call(P+u,"GET",tok=READONLY)
gd=g[2]["data"]; pd=j["data"]
rec("UV-26",g[0]==200 and set(gd)>= {"id","username","email","status","roles","createdAt","updatedAt","lastLoginAt","passwordChangedAt"} and gd["updatedAt"]==pd["updatedAt"] and gd["email"]=="uv26@qa41.test" and gd["status"]=="LOCKED" and "revokedSessions" not in gd,"GET keys=%s updatedAt eq=%s"%(sorted(gd),gd["updatedAt"]==pd["updatedAt"]))
# ---------- UV-29
u=T(); r0=row(u); out=[]
for tk,b in [(A,b'{"email":"a@b.test"}'),(None,b'{"email":"a@b.test"}'),(CUST,b"{}"),("garbage",None)]:
    s,h,j,t=call(P+u,"PATCH",tok=tk,body=b,hdr=False); out.append((s,err(j)))
s,h,j,t=call("/api/v1/users/abc","PATCH",tok=A,body=b"{}",hdr=False); out.append((s,err(j)))
rec("UV-29",all(o==(400,"CLIENT_MESSAGE_ID_INVALID") for o in out) and row(u)==r0,str(out))
# ---------- UV-12 live: no response contained EMPTY_UPDATE_REQUEST (checked from QA_LOG at end)
# ---------- 415 order observation (informational)
u=T(); out=[]
for nm,tk,idv in [("admin",A,u),("admin+abc",A,"abc"),("admin+unknown",A,rnd),("self",admin(u),u),("cust",CUST,u),("none",None,u)]:
    s,h,j,t=call(P+idv,"PATCH",tok=tk,body=b'{"email":"a@b.test"}',ctype="text/plain"); out.append((nm,s,err(j)))
print("   INFO 415 order (text/plain):",out)
print("\n%d PASS / %d FAIL"%(sum(1 for r in RES if r[1]),sum(1 for r in RES if not r[1])))
