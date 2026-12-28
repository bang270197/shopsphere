import sys; sys.path.insert(0,"<scratchpad>")
from q import *
CALLER=str(uuid.uuid4()); A=admin(CALLER)
def T(**k): return mk(uname(),**k)
# UU-20 re-run: boundary
u=T(); out=[]
e255="x"*(255-len("@a.co"))+"@a.co"; e256="x"*(256-len("@a.co"))+"@a.co"
s,_,j,_=patch(u,{"email":e255},tok=A); s2,_,j2,t2=patch(u,{"email":e256},tok=A)
rec("UU-20 (boundary rerun)",s==200 and len(e255)==255 and (s2,err(j2))==(400,"VALIDATION_ERROR") and e256 not in t2,"255 chars -> %s; 256 chars -> %s %s"%(s,s2,err(j2)))
# UU-43 rescan: error bodies + 200 body values
u=T(tokens=1); bodies=[]
for b in [{"email":"scan1@qa40.test","status":"LOCKED"},{"status":"ACTIVE"},{"username":"[]"},{"roles":1},{},{"status":"X"}]: bodies.append(patch(u,b,tok=A))
bodies.append(patch(u,"{bad",tok=A)); bodies.append(patch(rnd:=str(uuid.uuid4()),{"email":"a@b.test"},tok=A)); bodies.append(patch(u,{"email":"a@b.test"},tok=CUST)); bodies.append(patch(u,{"email":"a@b.test"},tok=A,hdr=False))
bad=[]
for s,h,j,t in bodies:
    low=t.lower()
    for w in ["hash","failed","deleted","version","refresh","session","$2a","fakehash","stack","exception","org.springframework","sql"]:
        if w in low: bad.append((s,w))
    if j and j.get("success") is True:
        if set(j["data"])!={"id","username","email","status","roles","createdAt","updatedAt","lastLoginAt","passwordChangedAt"}: bad.append((s,"keys"))
    if not nostore(h) and s!=400 : bad.append((s,"cache"))
    if "scan1@qa40.test" in t and s!=200 : bad.append((s,"echo email"))
rec("UU-43 (rescan: keys whitelist + error bodies)",not bad,"%d responses, bad=%s, cache-control on each=%s"%(len(bodies),bad,[h.get('cache-control') for _,h,_,_ in bodies]))
# UU-47b corrected
v=T(); out=[]
exp={"none":401,"cust":403,"readonly(user:read)":405,"updonly(user:update only)":403,"admin":405}
toks={"none":None,"cust":CUST,"readonly(user:read)":READONLY,"updonly(user:update only)":UPDONLY,"admin":A}
for m in ["PUT","POST","DELETE"]:
    for nm,tk in toks.items():
        s,h,j,t=call(P+v,m,tok=tk,body={"a":1} if m!="DELETE" else None); out.append((m,nm,s,err(j),h.get("allow")))
rec("UU-47b",all(o[2]==exp[o[1]] for o in out),str([(o[0],o[1],o[2],o[4]) for o in out]))
# -- UU-41/42 fault injection with DB triggers (test DB only)
sql("""CREATE OR REPLACE FUNCTION public.qa_fail() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN RAISE EXCEPTION 'qa injected failure'; END $$;""")
# 41: event insert fails
u=T(tokens=2); r0=row(u); sql("CREATE TRIGGER qa_ev_fail BEFORE INSERT ON identity.user_security_events FOR EACH ROW EXECUTE FUNCTION public.qa_fail()")
s,h,j,t=patch(u,{"email":"rb41@qa40.test","status":"LOCKED"},tok=A); sql("DROP TRIGGER qa_ev_fail ON identity.user_security_events")
rec("UU-41",s==500 and row(u)==r0 and active_tokens(u)==2 and nev(u)==0 and "qa injected" not in t,"event-insert failure -> %s %s; user row unchanged=%s tokens active=%d events=%d"%(s,err(j),row(u)==r0,active_tokens(u),nev(u)))
# 42: token revoke fails
u=T(tokens=2); r0=row(u); sql("CREATE TRIGGER qa_rt_fail BEFORE UPDATE ON identity.refresh_tokens FOR EACH ROW EXECUTE FUNCTION public.qa_fail()")
s,h,j,t=patch(u,{"status":"LOCKED"},tok=A); s2,_,j2,_=patch(u,{"status":"DISABLED","email":"rb42@qa40.test"},tok=A); sql("DROP TRIGGER qa_rt_fail ON identity.refresh_tokens")
rec("UU-42",s==500 and s2==500 and row(u)==r0 and active_tokens(u)==2 and nev(u)==0,"token-revoke failure -> %s,%s; user row unchanged=%s tokens=%d events=%d"%(s,s2,row(u)==r0,active_tokens(u),nev(u)))
s,h,j,t=patch(u,{"status":"LOCKED"},tok=A); rec("UU-41/42 after trigger drop works again",s==200 and active_tokens(u)==0,"%s"%s)
# user update fails (users table trigger) 
u=T(tokens=1); r0=row(u); sql("CREATE TRIGGER qa_u_fail BEFORE UPDATE ON identity.users FOR EACH ROW EXECUTE FUNCTION public.qa_fail()")
s,h,j,t=patch(u,{"email":"rb43@qa40.test"},tok=A); sql("DROP TRIGGER qa_u_fail ON identity.users")
rec("UU-41b users update failure -> 500, nothing changed",s==500 and row(u)==r0 and nev(u)==0,"%s %s"%(s,err(j)))
# --- 49: DB paused
e=dict(os.environ,DOCKER_HOST="unix://"+os.path.expanduser("~/.kiri/run/docker.sock"))
u=T()
subprocess.run(["docker","pause","qa40-pg"],env=e,capture_output=True); 
t0=time.time(); s,h,j,t=patch(u,{"email":"down@qa40.test"},tok=A); dt=time.time()-t0
subprocess.run(["docker","unpause","qa40-pg"],env=e,capture_output=True)
print("   UU-49 DB paused: %s %s in %.1fs"%(s,err(j),dt))
time.sleep(3); s2,_,j2,_=patch(u,{"email":"down2@qa40.test"},tok=A)
rec("UU-49 (DB paused, informational: ADR 0026 pt 12 accepts 500)",s in(500,503) and s2==200,"paused -> %s %s ; after unpause -> %s"%(s,err(j),s2))
print("\n%d PASS / %d FAIL"%(sum(1 for r in RES if r[1]),sum(1 for r in RES if not r[1])))
