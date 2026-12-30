import sys; sys.path.insert(0,"/private/tmp/claude-502/-Users-nguyenngocbang-Main-vibecode-shopsphere-management/4c681eef-59d7-4a13-8a9c-76e34272312d/scratchpad/qa42/s")
from q import *
CALLER=str(uuid.uuid4()); A=admin(CALLER)
def T(**k): return mk(uname(),**k)
def st(u): return sql("select coalesce(deleted_at::text,'NULL')||'|'||updated_at::text||'|'||status from identity.users where id='%s'"%u)
def full(u): return st(u)+"|tok="+tokrows(u)+"|ev="+str(nev(u))+"|ur="+sql("select count(*) from identity.user_roles where user_id='%s'"%u)
def evt(u): return [e[0] for e in events(u)]
def d(r): return (r[0],err(r[2]))
K4={"id","deleted","deletedAt","revokedSessions"}
# XD-01 + 07 + 11 + 12 (ACTIVE, 2 roles later)
u=T(); n_users=int(sql("select count(*) from identity.users")); s,h,j,t=delete(u,tok=A)
dl,up,stt=st(u).split("|"); ev=events(u)
data=j["data"] if j else {}
def iso(x): # normalise db ts text to compare with ISO
    return x
dbdel=sql("select to_char(deleted_at at time zone 'UTC','YYYY-MM-DD\"T\"HH24:MI:SS.MS\"Z\"') from identity.users where id='%s'"%u)
dbup=sql("select to_char(updated_at at time zone 'UTC','YYYY-MM-DD\"T\"HH24:MI:SS.MS\"Z\"') from identity.users where id='%s'"%u)
rec("XD-01",s==200 and set(data)==K4 and data["id"]==u and data["deleted"] is True and data["revokedSessions"]==0 and nostore(h) and dl!="NULL","%s keys=%s no-store=%s data=%s"%(s,sorted(data),nostore(h),data))
rec("XD-07",data.get("deletedAt")==dbdel and dbdel==dbup,"api=%s db_deleted=%s db_updated=%s raw_db=%s"%(data.get("deletedAt"),dbdel,dbup,st(u)))
m=json.loads(ev[0][2]) if ev else {}
rec("XD-11",len(ev)==1 and ev[0][0]=="ACCOUNT_DELETED" and ev[0][1]==CALLER and m.get("source")=="ADMIN_MANUAL" and m.get("oldStatus")=="ACTIVE" and m.get("deletedAt") and m.get("revokedSessions")==0,"events=%s result=%s"%(ev,sql("select result from identity.user_security_events where user_id='%s'"%u)))
rec("XD-12",int(sql("select count(*) from identity.users where id='%s'"%u))==1 and int(sql("select count(*) from identity.users"))==n_users,"row still present, users count unchanged %d"%n_users)
# XD-02/03
for stname,tc in [("LOCKED","XD-02"),("DISABLED","XD-03")]:
    u=T(status=stname); s,h,j,t=delete(u,tok=A); m=json.loads(events(u)[0][2]) if events(u) else {}
    rec(tc,s==200 and j["data"]["deleted"] is True and m.get("oldStatus")==stname and st(u).split("|")[0]!="NULL","%s oldStatus=%s"%(s,m.get("oldStatus")))
# XD-04 already deleted
u=T(); delete(u,tok=A); f0=full(u); s,h,j,t=delete(u,tok=A)
rec("XD-04",d((s,h,j))==(404,"USER_NOT_FOUND") and full(u)==f0 and nev(u)==1 and nostore(h),"%s %s ev=%d"%(s,err(j),nev(u)))
u=T(deleted=True); f0=full(u); s,h,j,t=delete(u,tok=A); rec("XD-04b (soft-deleted via SQL, no events)",d((s,h,j))==(404,"USER_NOT_FOUND") and full(u)==f0,"%s %s"%(s,err(j)))
# XD-05 self
u=T(); f0=full(u); s,h,j,t=delete(u,tok=admin(u)); rec("XD-05",d((s,h,j))==(403,"SELF_DELETE_NOT_ALLOWED") and full(u)==f0 and nostore(h),"%s %s"%(s,err(j)))
# XD-06 last admin
neutralize_admins(); tgt=T(roles=("ADMIN",),tokens=2); f0=full(tgt); s,h,j,t=delete(tgt,tok=A)
rec("XD-06",d((s,h,j))==(409,"LAST_ACTIVE_ADMIN_PROTECTED") and full(tgt)==f0 and tokrows(tgt).startswith("2|") and nostore(h),"%s %s %s msg=%s"%(s,err(j),full(tgt)==f0,j["error"].get("message") if j else None))
# XD-08 / 09
u=T(tokens=3); add_token_ex(u,revoked=True); s,h,j,t=delete(u,tok=A)
rec("XD-08",s==200 and j["data"]["revokedSessions"]==3 and tokrows(u)=="0|4|4","%s rev=%s tok=%s"%(s,j["data"]["revokedSessions"],tokrows(u)))
u=T(); s,h,j,t=delete(u,tok=A); rec("XD-09",s==200 and j["data"]["revokedSessions"]==0,"%s"%j["data"]["revokedSessions"])
# 08b: expired token (not active but unrevoked) and families
u=T(tokens=1); add_token_ex(u,expired=True); fam=str(uuid.uuid4()); add_token_ex(u,family=fam); add_token_ex(u,family=fam); s,h,j,t=delete(u,tok=A)
rec("XD-08b (1 + expired-unrevoked + 2 same family) revokedSessions policy",s==200,"revokedSessions=%s tokrows=%s (ADR0028 pt7: tokens changed in request)"%(j["data"]["revokedSessions"],tokrows(u)))
# XD-10 roles
u=T(roles=("STAFF","CUSTOMER")); b4=sql("select string_agg(role_id::text,',' order by role_id) from identity.user_roles where user_id='%s'"%u); s,h,j,t=delete(u,tok=A)
af=sql("select string_agg(role_id::text,',' order by role_id) from identity.user_roles where user_id='%s'"%u); dd=sql("select count(*) from identity.user_roles where user_id='%s' and deleted_at is not null"%u)
rec("XD-10",s==200 and b4==af and b4.count(",")==1 and dd=="0","roles same=%s soft-deleted links=%s"%(b4==af,dd))
# XD-13 later; XD-15
u=T(email=None); un=sql("select username from identity.users where id='%s'"%u); delete(u,tok=A)
s1,_,j1,_=call("/api/v1/users?size=100&keyword=%s"%un,"GET",tok=A); s1b,_,j1b,_=call("/api/v1/users?size=100","GET",tok=A)
s2,_,j2,_=call(P+u,"GET",tok=A); s3,_,j3,_=patch(u,{"email":"zz@qa42.test"},tok=A)
lst=json.dumps(j1b)
rec("XD-15",s2==404 and err(j2)=="USER_NOT_FOUND" and s3==404 and err(j3)=="USER_NOT_FOUND" and u not in json.dumps(j1) and un not in lst and s1==200,"list=%s detail=%s,%s patch=%s,%s"%(s1,s2,err(j2),s3,err(j3)))
# XD-17 401s
u=T(); f0=full(u)
r=[delete(u,tok=""),delete(u,tok="garbage.not.jwt"),delete(u,tok=EXPIRED),delete(u,tok=b64(secrets.token_bytes(32))),delete(u,tok=jwt(["user:delete"],["ADMIN"],secret=b"wrong-secret-wrong-secret-wrong-secret-xx"))]
rec("XD-17",[d(x) for x in r]==[(401,"MISSING_ACCESS_TOKEN"),(401,"INVALID_ACCESS_TOKEN"),(401,"ACCESS_TOKEN_EXPIRED"),(401,"UNSUPPORTED_TOKEN_TYPE"),(401,"INVALID_ACCESS_TOKEN")] and full(u)==f0 and all(nostore(x[1]) for x in r),str([d(x) for x in r]))
# XD-18 403s
res=[]
for name,tk in [("CUSTOMER",CUST),("READONLY",READONLY),("UPDONLY",UPDONLY),("userRead+update",jwt(["user:read","user:update"],["ADMIN"]))]:
    for lab,idv in [("real",u),("unknown",str(uuid.uuid4())),("abc","abc")]:
        x=delete(idv,tok=tk); res.append((name,lab,d(x)))
rec("XD-18",all(r[2]==(403,"FORBIDDEN") for r in res) and full(u)==f0,str([r for r in res if r[2]!=(403,"FORBIDDEN")])+" (empty list = all 12 combos 403 FORBIDDEN)")
# role ADMIN without perm 403, perm without role ADMIN OK(ADR pt3)
x=delete(u,tok=jwt(["user:delete"],["CUSTOMER"],sub=str(uuid.uuid4()))); un_=T(); y=delete(un_,tok=jwt(["user:delete"],["CUSTOMER"],sub=str(uuid.uuid4())))
rec("XD-18b (ADR0028 pt3: only perm checked)",y[0]==200 and delete(T(),tok=jwt(["user:read"],["ADMIN"]))[0]==403,"perm-only token(CUSTOMER role)=%s; ADMIN role w/o perm=403"%y[0])
# XD-19 400
bad=["abc","123","%20","00000000-0000-0000-0000-00000000000","00000000-0000-0000-0000-0000000000000","g0000000-0000-0000-0000-000000000000","urn:uuid:00000000-0000-0000-0000-000000000000"]
rr=[(b,d(delete(b,tok=A))) for b in bad]
rec("XD-19",all(x[1]==(400,"INVALID_UUID") for x in rr),str([x for x in rr if x[1]!=(400,"INVALID_UUID")])+" (empty = all invalid forms -> 400 INVALID_UUID)")
xb=delete("{00000000-0000-0000-0000-000000000000}",tok=A); rec("XD-19c braces form (observation: Tomcat rejects before app, same for GET/PATCH)",xb[0]==400,"%s content-type=%s"%(xb[0],xb[1].get("content-type")))
# XD-20
s,h,j,t=delete(str(uuid.uuid4()),tok=A); rec("XD-20",(s,err(j))==(404,"USER_NOT_FOUND") and nostore(h),"%s %s"%(s,err(j)))
# XD-21 self + deleted id -> 404
u=T(deleted=True); s,h,j,t=delete(u,tok=admin(u)); rec("XD-21",(s,err(j))==(404,"USER_NOT_FOUND"),"%s %s"%(s,err(j)))
# CUSTOMER + unknown id -> 403 (18) ; self + unknown id? sub=id not in db -> 404
nid=str(uuid.uuid4()); s,h,j,t=delete(nid,tok=admin(nid)); rec("XD-21b (self-sub but id absent)",(s,err(j))==(404,"USER_NOT_FOUND"),"%s %s"%(s,err(j)))
# XD-22 burned names
u=T(); un=sql("select username from identity.users where id='%s'"%u); em=sql("select email from identity.users where id='%s'"%u); delete(u,tok=A)
o=T(); s1,_,j1,_=patch(o,{"username":un},tok=A); s2,_,j2,_=patch(o,{"email":em.upper()},tok=A)
rb=lambda body: call("/api/v1/auth/register","POST",tok="",body=body)
s3,_,j3,_=rb({"username":un,"email":"fresh_%s@qa42.test"%secrets.token_hex(3),"password":"Qa42Test@2026x","confirmPassword":"Qa42Test@2026x","fullName":"Qa Fortytwo","phone":"0912345678"}); s4,_,j4,_=rb({"username":uname("rg"),"email":em,"password":"Qa42Test@2026x","confirmPassword":"Qa42Test@2026x","fullName":"Qa Fortytwo","phone":"0912345678"})
rec("XD-22",(s1,err(j1),s2,err(j2))==(409,"USERNAME_ALREADY_EXISTS",409,"EMAIL_ALREADY_EXISTS"),"PATCH %s,%s %s,%s ; register %s %s / %s %s %s"%(s1,err(j1),s2,err(j2),s3,err(j3),s4,err(j4),(j3 or {}).get("error",{}).get("message")))
rec("XD-22b register",(s3,err(j3),s4,err(j4))==(409,"USERNAME_ALREADY_EXISTS",409,"EMAIL_ALREADY_EXISTS"),"register %s %s / %s %s"%(s3,err(j3),s4,err(j4)))
# XD-24 / 26
neutralize_admins(); a=T(roles=("ADMIN",)); b=T(roles=("ADMIN",)); s,h,j,t=delete(b,tok=admin(a)); rec("XD-24",s==200 and active_admins()==1,"%s activeAdmins=%d"%(s,active_admins()))
for sn in ["LOCKED","DISABLED"]:
    neutralize_admins(); a=T(roles=("ADMIN",)); b=T(roles=("ADMIN",),status=sn); s,h,j,t=delete(b,tok=A); rec("XD-26 (%s admin)"%sn,s==200 and active_admins()==1,"%s"%s)
# 26b: last ADMIN is deleted->? deleting a STAFF with ADMIN present ok; deleting soft-deleted ADMIN
# XD-30 body ignored
for lab,body,ct in [("reason+userId",{"reason":"x","userId":str(uuid.uuid4())},"application/json"),("malformed json","{bad",  "application/json"),("text/plain","hello","text/plain"),("array","[1,2]","application/json")]:
    u=T(); s,h,j,t=delete(u,body=body,tok=A,ctype=ct); m=json.loads(events(u)[0][2]) if events(u) else {}
    rec("XD-30 body=%s"%lab,s==200 and set(j["data"])==K4 and "reason" not in t and "reason" not in json.dumps(m) and nev(u)==1,"%s meta=%s"%(s,m))
# the body userId must not redirect deletion
v=T(); w=T(); s,h,j,t=delete(v,body={"userId":w,"id":w},tok=A); rec("XD-30b body id ignored",s==200 and j["data"]["id"]==v and st(w).split("|")[0]=="NULL","target=%s other deleted_at=%s"%(j["data"]["id"]==v,st(w).split("|")[0]))
# XD-31 leakage
u=T(email="leak_%s@qa42.test"%secrets.token_hex(3)); un=sql("select username from identity.users where id='%s'"%u); em=sql("select email from identity.users where id='%s'"%u); tk=add_token(u); s,h,j,t=delete(u,tok=A)
meta=events(u)[0][2]
rec("XD-31",s==200 and un not in t and em not in t and "password" not in t.lower() and "hash" not in t.lower() and tk not in t and un not in meta and em not in meta and tk not in meta and "@" not in meta,"body=%s meta=%s"%(t,meta))
errs=[delete(u,tok=A),delete("abc",tok=A),delete(u,tok=CUST),delete(u,tok="")]
rec("XD-31b error no-store",all(nostore(e[1]) for e in errs) and all(un not in e[3] and em not in e[3] for e in errs),str([(e[0],e[1].get("cache-control")) for e in errs]))
# XD-32
x=delete(T(),tok=A,hdr=False); x2=delete(T(),tok="",hdr=False); x3=delete("abc",tok=A,hdr=False); x4=delete(T(),tok=A,extra={"X-Client-Message-Id":"x"})
rec("XD-32",[d(x),d(x2),d(x3),d(x4)]==[(400,"CLIENT_MESSAGE_ID_INVALID")]*4,str([d(x),d(x2),d(x3),d(x4)])+" nostore(x)=%s"%nostore(x[1]))
# XD-33
u=T(); out=[]
for m_ in ["POST","PUT","OPTIONS_SKIP"]:
    if m_.endswith("SKIP"): continue
    x=call(P+u,m_,tok=A,body={}); out.append((m_,x[0],err(x[2]),x[1].get("allow")))
x=call("/api/v1/users","DELETE",tok=A); out.append(("DELETE /users",x[0],err(x[2]),x[1].get("allow")))
x=call("/api/v1/users/","DELETE",tok=A); out.append(("DELETE /users/",x[0],err(x[2]),x[1].get("allow")))
ok=all(o[1]==405 for o in out[:3]) and all(set(a.strip() for a in (o[3] or "").split(","))=={"GET","PATCH","DELETE"} for o in out[:2]) and set(a.strip() for a in (out[2][3] or "").split(","))=={"GET"}
rec("XD-33",ok,str(out))
o2=[("POST CUST",d(call(P+u,"POST",tok=CUST,body={}))),("POST none",d(call(P+u,"POST",tok="",body={}))),("DELETE /users CUST",d(call("/api/v1/users","DELETE",tok=CUST))),("DELETE /users none",d(call("/api/v1/users","DELETE",tok=""))),("POST user:read only",d(call(P+u,"POST",tok=READONLY,body={})))]
rec("XD-33b order 401->403->405",[x[1] for x in o2]==[(403,"FORBIDDEN"),(401,"MISSING_ACCESS_TOKEN"),(403,"FORBIDDEN"),(401,"MISSING_ACCESS_TOKEN"),(405,"METHOD_NOT_ALLOWED")] ,str(o2))
# HEAD/OPTIONS/TRACE
x=call(P+u,"OPTIONS",tok=A); rec("XD-33c OPTIONS observed",True,"OPTIONS %s allow=%s"%(x[0],x[1].get("allow")))
# case/format of uuid
u=T(); s,h,j,t=delete(u.upper(),tok=A); rec("XD-19b uppercase UUID (observe)",s in(200,400),"%s %s"%(s,err(j)))
# QA-10 deleting non-ADMIN while no ADMIN ACTIVE exists (guard must not fire for non-admin targets)
neutralize_admins(); v=T(roles=("STAFF",)); s,h,j,t=delete(v,tok=A); rec("QA-10 delete STAFF while 0 ADMIN ACTIVE",s==200,"%s %s activeAdmins=%d"%(s,err(j),active_admins()))
v=T(roles=("CUSTOMER",),status="LOCKED"); s,h,j,t=delete(v,tok=A); rec("QA-10b delete LOCKED CUSTOMER while 0 ADMIN ACTIVE",s==200,"%s"%s)
# QA-11 delete LOCKED/DISABLED ADMIN when NO other ACTIVE ADMIN exists (must be 200: does not reduce active admins)
for sn in ["LOCKED","DISABLED"]:
    neutralize_admins(); t_=T(roles=("ADMIN",),status=sn,tokens=1); s,h,j,t=delete(t_,tok=A); rec("QA-11 delete %s ADMIN with 0 other ACTIVE ADMIN"%sn,s==200,"%s %s"%(s,err(j)))
print("\nSUMMARY",sum(1 for r in RES if r[1]),"pass",sum(1 for r in RES if not r[1]),"fail")
