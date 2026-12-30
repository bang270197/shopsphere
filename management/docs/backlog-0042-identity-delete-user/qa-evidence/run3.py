import sys,os; sys.path.insert(0,os.path.dirname(os.path.abspath(__file__)))
from q import *
A=admin(str(uuid.uuid4()))
def T(**k): return mk(uname(),**k)
E=dict(os.environ,DOCKER_HOST="unix://"+os.path.expanduser("~/.kiri/run/docker.sock"))
def holder(u):
    p=subprocess.Popen(["docker","exec","-i","qa42-pg","psql","-U","shopsphere","-d","shopsphere","-At","-v","ON_ERROR_STOP=1"],stdin=subprocess.PIPE,stdout=subprocess.PIPE,stderr=subprocess.PIPE,text=True,env=E)
    p.stdin.write("BEGIN;\nSELECT id FROM identity.users WHERE id='%s' FOR UPDATE;\n"%u); p.stdin.flush(); time.sleep(1.0); return p
def finish(p,sqltxt):
    p.stdin.write(sqltxt+"\nCOMMIT;\n"); p.stdin.close(); p.wait(timeout=30)
def snap(u): return (row(u),sql("select deleted_at is null from identity.users where id='%s'"%u),tokrows(u),nev(u),sql("select count(*) from identity.user_roles where user_id='%s'"%u))
sql("""CREATE OR REPLACE FUNCTION public.qa_fail() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN RAISE EXCEPTION 'qa injected failure SECRETMARK'; END $$;""")
cases=[("XD-13a event insert fails","identity.user_security_events","BEFORE INSERT","")
,("XD-13b refresh_tokens update fails","identity.refresh_tokens","BEFORE UPDATE","")
,("XD-13c users update fails","identity.users","BEFORE UPDATE","WHEN (NEW.deleted_at IS NOT NULL)")
,("XD-13d event insert fails (target has 0 tokens)","identity.user_security_events","BEFORE INSERT","")]
for name,tbl,when,cond in cases:
    u=T(tokens=0 if name.endswith("0 tokens)") else 3); s0=snap(u)
    sql("CREATE TRIGGER qa_fail_trg %s ON %s FOR EACH ROW %s EXECUTE FUNCTION public.qa_fail()"%(when,tbl,cond))
    try:
        s,h,j,t=delete(u,tok=A)
    finally:
        sql("DROP TRIGGER qa_fail_trg ON %s"%tbl)
    s1=snap(u)
    rec(name,s==500 and s1==s0 and "SECRETMARK" not in t and "qa_fail" not in t and nostore(h) and s1[1]=="t","%s %s snapshotSame=%s deleted_at_null=%s body=%s"%(s,err(j),s0==s1,s1[1],t[:160]))
    s,h,j,t=delete(u,tok=A); rec(name+" -> retry after trigger dropped works",s==200 and nev(u)==1,"%s revoked=%s"%(s,(j or {}).get("data",{}).get("revokedSessions")))
# last-admin 409 path leaves everything (with failing trigger irrelevant) - covered in run1
# TOCTOU-1: row soft-deleted between pre-read and lock
u=T(tokens=2); res=[None]; p=holder(u)
th=threading.Thread(target=lambda: res.__setitem__(0,delete(u,tok=A))); th.start(); time.sleep(2.0)
finish(p,"UPDATE identity.users SET deleted_at=now() WHERE id='%s';"%u); th.join(40); s,h,j,t=res[0]
rec("QA-01 TOCTOU soft-deleted by another tx after pre-read",(s,err(j))==(404,"USER_NOT_FOUND") and nev(u)==0 and active_tokens(u)==2,"%s %s events=%d activeTokens=%d"%(s,err(j),nev(u),active_tokens(u)))
# TOCTOU-2: status changed to LOCKED by other tx while waiting -> oldStatus LOCKED (fresh read)
u=T(tokens=2); res=[None]; p=holder(u)
th=threading.Thread(target=lambda: res.__setitem__(0,delete(u,tok=A))); th.start(); time.sleep(2.0)
finish(p,"UPDATE identity.users SET status='LOCKED' WHERE id='%s';"%u); th.join(40); s,h,j,t=res[0]
m=json.loads(events(u)[0][2]) if events(u) else {}
rec("QA-02 fresh status read after lock wait (oldStatus=LOCKED)",s==200 and m.get("oldStatus")=="LOCKED" and nev(u)==1,"%s meta=%s"%(s,m))
# TOCTOU-3: tokens revoked by other tx while waiting -> revokedSessions counts only those revoked in request
u=T(tokens=3); res=[None]; p=holder(u)
th=threading.Thread(target=lambda: res.__setitem__(0,delete(u,tok=A))); th.start(); time.sleep(2.0)
finish(p,"UPDATE identity.refresh_tokens SET revoked_at=now() WHERE user_id='%s' AND id IN (SELECT id FROM identity.refresh_tokens WHERE user_id='%s' LIMIT 1);"%(u,u)); th.join(40); s,h,j,t=res[0]
rec("QA-03 token revoked by other tx while waiting -> revokedSessions=2",s==200 and j["data"]["revokedSessions"]==2 and tokrows(u).startswith("0|"),"%s rs=%s tok=%s"%(s,j["data"]["revokedSessions"],tokrows(u)))
# TOCTOU-4: ADMIN target, other tx makes the only other ADMIN inactive during wait -> 409
neutralize_admins(); a=T(roles=("ADMIN",)); b=T(roles=("ADMIN",)); res=[None]; p=holder(a)
th=threading.Thread(target=lambda: res.__setitem__(0,delete(a,tok=A))); th.start(); time.sleep(2.0)
finish(p,"UPDATE identity.users SET status='LOCKED' WHERE id='%s';"%b); th.join(40); s,h,j,t=res[0]
rec("QA-04 other ADMIN locked (committed) while delete waits -> 409, target intact",(s,err(j))==(409,"LAST_ACTIVE_ADMIN_PROTECTED") and sql("select deleted_at is null from identity.users where id='%s'"%a)=="t","%s %s active=%d"%(s,err(j),active_admins()))
# TOCTOU-5: invalid uuid / forbidden does not wait for lock
u=T(); p=holder(u); t0=time.time(); s,h,j,t=delete("abc",tok=A); s2,_,j2,_=delete(u,tok=CUST); dt=time.time()-t0; finish(p,"")
rec("QA-05 400/403 do not wait for row lock",(s,err(j),s2,err(j2))==(400,"INVALID_UUID",403,"FORBIDDEN") and dt<5,"%.1fs"%dt)
# lock timeout / long lock: DELETE while row locked 6s -> eventually completes
u=T(tokens=1); res=[None]; p=holder(u); th=threading.Thread(target=lambda: res.__setitem__(0,delete(u,tok=A))); th.start(); time.sleep(6); finish(p,""); th.join(40)
rec("QA-06 delete waits on a 6s row lock then completes",res[0][0]==200,"%s"%res[0][0])
# DB down
u=T(tokens=2); s0=snap(u)
subprocess.run(["docker","stop","qa42-pg"],env=E,capture_output=True)
out=[]
for b_ in [None]:
    t0=time.time(); s,h,j,t=delete(u,tok=A); out.append((s,err(j),round(time.time()-t0,1),any(w in t.lower() for w in ("jdbc","postgres","hikari","sql")),nostore(h)))
subprocess.run(["docker","start","qa42-pg"],env=E,capture_output=True); time.sleep(8)
for i in range(10):
    try:
        s2,h2,j2,t2=delete(u,tok=A)
        if s2==200: break
    except Exception as ex: pass
    time.sleep(3)
rec("XD-34 black-box DB stopped",out[0][0] in (500,503) and not out[0][3],"during outage=%s ; after restart=%s revoked=%s (ADR0028 pt11: 500 acceptable, 503 mapped in unit tests)"%(out,s2,(j2 or {}).get("data",{}).get("revokedSessions")))
print("\nSUMMARY",sum(1 for r in RES if r[1]),"pass",sum(1 for r in RES if not r[1]),"fail")
