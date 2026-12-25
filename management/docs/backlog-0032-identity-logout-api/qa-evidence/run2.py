exec(open('/private/tmp/claude-502/-Users-nguyenngocbang-Main-vibecode-shopsphere-management/356de89d-1673-40c1-b4e3-ef64a3f32882/scratchpad/run.py').read().split("# TC-01")[0])
import concurrent.futures as cf
# TC-03b redo
u3b,t3b=mk("c2",2); fam0=psql("select family_id from identity.refresh_tokens where user_id='%s' limit 1"%uid(u3b))
print(psql("update identity.refresh_tokens set created_at=now()-interval '2 hours', expires_at=now()-interval '1 hour' where family_id='%s' returning id"%fam0))
c,h,j,_=LO(t3b[0][0]); chk("TC-03b-expired-token-not-counted",c==200 and j["data"]["revokedSessions"]==1,f"{c} {j['data']} revoked={revoked(u3b)}")
# pre-revoked token
u3c,t3c=mk("c3",2); psql("update identity.refresh_tokens set revoked_at=now() where family_id=(select family_id from identity.refresh_tokens where user_id='%s' limit 1)"%uid(u3c))
c,h,j,_=LO(t3c[0][0]); chk("TC-03c-prerevoked-not-counted",c==200 and j["data"]["revokedSessions"]==1,f"{c} {j['data']}")
# TC-12
uu,tt=mk("g",2); psql("update identity.users set deleted_at=now(), status='DISABLED' where id='%s'"%uid(uu)); c,h,j,_=LO(tt[0][0])
chk("TC-12",c==200 and j["data"]["revokedSessions"]==2 and revoked(uu)=="2|2",f"{c} {j and j['data']}")
# TC-13 no roles
uu,tt=mk("h",1); psql("delete from identity.user_roles where user_id='%s'"%uid(uu)); a=jwt(claims(uu,roles=[],perms=[])); c,h,j,_=LO(a)
chk("TC-13",c==200 and j["data"]["revokedSessions"]==1,f"user_roles removed; jwt with empty roles/perms: {c} {j and j['data']}")
# user not in DB
c,h,j,_=LO(jwt(claims(uu,sub=str(uuid.uuid4())))); chk("QA-unknown-user",c==200 and j["data"]["revokedSessions"]==0,f"{c} {j and j['data']}")
# TC-14 rollback on DB failure during revoke (trigger on refresh_tokens UPDATE)
uu,tt=mk("i",2)
psql("create or replace function identity.qa_fail() returns trigger as $$ begin raise exception 'qa forced failure'; end $$ language plpgsql")
psql("create trigger qa_trg_rt before update on identity.refresh_tokens for each row execute function identity.qa_fail()")
ev0=events(uu); c,h,j,_=LO(tt[0][0]); print(c,j)
chk("TC-14",c==500 and revoked(uu)=="0|2" and events(uu)==ev0,f"{c} {code(j)} db={revoked(uu)} events={events(uu)} body={json.dumps(j,ensure_ascii=False)}")
psql("drop trigger qa_trg_rt on identity.refresh_tokens")
# TC-15 failure on event insert
psql("create trigger qa_trg_ev before insert on identity.user_security_events for each row when (new.event_type='LOGOUT') execute function identity.qa_fail()")
c,h,j,_=LO(tt[0][0]); print(c,j)
chk("TC-15",c==500 and revoked(uu)=="0|2" and events(uu)==ev0,f"{c} {code(j)} db={revoked(uu)} events={events(uu)} body={json.dumps(j,ensure_ascii=False)}")
psql("drop trigger qa_trg_ev on identity.user_security_events")
c,h,j,_=LO(tt[0][0]); chk("TC-14/15-recovery",c==200 and j["data"]["revokedSessions"]==2,f"after triggers dropped: {c} {j['data']}")
# TC-16
chk("TC-16",revoked(uu)=="2|2" and psql("select count(*) from identity.refresh_tokens where user_id='%s' and revoked_at is null and expires_at>now()"%uid(uu))=="0","no unrevoked live tokens after logout (DB-side)")
# TC-17 concurrent
ok=True; det=[]
for rnd in range(5):
    uu,tt=mk("j",3); a=tt[0][0]
    with cf.ThreadPoolExecutor(2) as ex: rs=list(ex.map(lambda _:LO(a),range(2)))
    s=sum(r[2]["data"]["revokedSessions"] for r in rs); e=events(uu)
    det.append((rs[0][0],rs[1][0],[r[2]["data"]["revokedSessions"] for r in rs],e)); ok&= all(r[0]==200 for r in rs) and s==3 and e=="2"
chk("TC-17",ok,"2 concurrent x5 rounds (3 families): "+str(det))
ok=True; det=[]
uu,tt=mk("k",6); a=tt[0][0]
with cf.ThreadPoolExecutor(8) as ex: rs=list(ex.map(lambda _:LO(a),range(8)))
s=sum(r[2]["data"]["revokedSessions"] for r in rs); chk("QA-concurrent-8x",all(r[0]==200 for r in rs) and s==6 and events(uu)=="8",f"8 concurrent, 6 families: {[r[2]['data']['revokedSessions'] for r in rs]} sum={s} events={events(uu)}")
# TC-19
uu,tt=mk("l",2); c,h,j,txt=LO(tt[0][0],h={"User-Agent":"QA-Agent/1.0","Cookie":"refresh_token="+tt[0][1].split("=")[1].split(";")[0]})
print(psql("select user_id,actor_user_id,event_type,result,ip_address,user_agent,description,metadata from identity.user_security_events where event_type='LOGOUT' and user_id='%s'"%uid(uu)))
row=psql("select user_id=actor_user_id and user_id='%s', ip_address, user_agent, metadata::text, description from identity.user_security_events where event_type='LOGOUT' and user_id='%s'"%(uid(uu),uid(uu)))
tkn=tt[0][0].split(".")[1]; rtv=tt[0][1].split("=")[1].split(";")[0]
chk("TC-19",row.startswith("t|127.0.0.1|QA-Agent/1.0|") and "ALL_DEVICES" in row and '"revokedSessions": 2' in row and tt[0][0] not in row and rtv not in row,row)
# TC-21
a=tt[0][0]
out={}
for n,cm in{"missing":False,"bad":"xyz","future":"qa-29990101000000000","empty":""}.items():
    c,h,j,_=req("POST","/api/v1/auth/logout",headers={"Authorization":"Bearer "+a},cmid=cm if cm is not False else None); out[n]=(c,code(j))
c,h,j,_=req("POST","/api/v1/auth/logout",headers={},cmid=False); out["missing+notoken"]=(c,code(j))
chk("TC-21",all(out[k]==(400,"CLIENT_MESSAGE_ID_INVALID") for k in out),str(out))
# TC-22 body
uu,tt=mk("m",1)
r=[req("POST","/api/v1/auth/logout",headers={"Authorization":"Bearer "+tt[0][0],"Content-Type":"application/json"},raw=b"{not json")]
r.append(req("POST","/api/v1/auth/logout",headers={"Authorization":"Bearer "+tt[0][0],"Content-Type":"text/weird"},raw=b"hello"))
r.append(req("POST","/api/v1/auth/logout",headers={"Authorization":"Bearer "+tt[0][0]},body={"a":1}))
chk("TC-22",all(x[0]==200 for x in r),str([(x[0],x[2] and x[2].get('data')) for x in r]))
# TC-23
uu,tt=mk("n",2); out={}
for m in("GET","PUT","DELETE","PATCH"):
    c,h,j,_=req(m,"/api/v1/auth/logout",headers={"Authorization":"Bearer "+tt[0][0]}); out[m]=c
chk("TC-23",all(v!=200 for v in out.values()) and revoked(uu)=="0|2",f"{out} db={revoked(uu)}")
# TC-24 regression
u=newuser("o"); c1=login(u)[0]
c2=req("GET","/api/v1/users/me",headers={})[0]; c3=req("GET","/api/v1/anything",headers={"Authorization":"Bearer "+jwt(claims(u))})[0]
c4=req("POST","/api/v1/auth/refresh",headers={})[0]; c5=req("GET","/actuator/health",cmid=False)[0]
chk("TC-24",c1==200 and c2 in(401,403) and c3 in(401,403,404) and c5==200,f"login={c1} no-token other endpoint={c2} with-valid-bearer other endpoint={c3} refresh={c4} health={c5}")
# valid bearer on other endpoints still closed (auth filter only for logout)
c,h,j,_=req("POST","/api/v1/auth/login",headers={"Authorization":"Bearer garbage"},body={"identifier":u,"password":"StrongPass123"}); print("login with garbage bearer",c)
c6,h6,j6,_=req("GET","/api/v1/auth/logout",headers={"Authorization":"Bearer "+jwt(claims(u))}); print("GET logout valid",c6,code(j6))
chk("QA-login-ignores-bearer",c==200,f"login with garbage Authorization header: {c}")
c7,_,j7,_=req("GET","/api/v1/products",headers={"Authorization":"Bearer "+jwt(claims(u))}); chk("QA-other-endpoint-closed-with-valid-jwt",c7 in(401,403),f"{c7} {code(j7)}")
# TC-25 envelope
outs=[]
for tk in[None,"abc.def.ghi",jwt(claims(u,exp=now-1000,iat=now-2000)),rt if (rt:=tok(u)[1].split("=")[1].split(";")[0]) else None]:
    hh={"Authorization":"Bearer "+tk} if tk else {}
    c,h,j,txt=req("POST","/api/v1/auth/logout",headers=hh); outs.append((c,sorted(j.keys()),sorted(j["error"].keys()),j["error"]["message"],h.get("Content-Type"),h.get("Cache-Control"),h.get("WWW-Authenticate")))
for o in outs: print(o)
chk("TC-25",all(o[0]==401 and o[1]==outs[0][1] and o[2]==outs[0][2] and "application/json" in (o[4] or "") and not re.search(r"Exception|at com\.|jose|nimbus",o[3],re.I) for o in outs),str([o[3] for o in outs]))
open("/private/tmp/claude-502/-Users-nguyenngocbang-Main-vibecode-shopsphere-management/356de89d-1673-40c1-b4e3-ef64a3f32882/scratchpad/ev/results2.txt","w").write("\n".join(map(str,R)))
