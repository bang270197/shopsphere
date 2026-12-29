import sys; sys.path.insert(0,".")
from q import *
A=admin(str(uuid.uuid4()))
def T(**k): return mk(uname(),**k)
def evt(u): return [e[0] for e in events(u)]
def holder(u,hold_sql_after,delay=2.0):
    """Hold FOR UPDATE on user row, run PATCH meanwhile, then apply hold_sql_after and commit."""
    e=dict(os.environ,DOCKER_HOST="unix://"+os.path.expanduser("~/.kiri/run/docker.sock"))
    p=subprocess.Popen(["docker","exec","-i","qaq41-pg","psql","-U","shopsphere","-d","shopsphere","-At","-v","ON_ERROR_STOP=1"],stdin=subprocess.PIPE,stdout=subprocess.PIPE,stderr=subprocess.PIPE,text=True,env=e)
    p.stdin.write("BEGIN;\nSELECT id FROM identity.users WHERE id='%s' FOR UPDATE;\n"%u); p.stdin.flush(); time.sleep(1.0)
    return p
def finish(p,sqltxt):
    p.stdin.write(sqltxt+"\nCOMMIT;\n"); p.stdin.close(); p.wait(timeout=30)
# QA-01 TOCTOU: soft-deleted between pre-read and locked write -> 404
u=T(tokens=2); res=[None]
p=holder(u,None); th=threading.Thread(target=lambda: res.__setitem__(0,patch(u,{"email":"tt1@qa41.test","status":"LOCKED"},tok=A))); th.start(); time.sleep(2.0)
finish(p,"UPDATE identity.users SET deleted_at=now() WHERE id='%s';"%u); th.join(40)
s,h,j,t=res[0]; rec("QA-01 TOCTOU: user soft-deleted after pre-read, before locked write",(s,err(j))==(404,"USER_NOT_FOUND") and nev(u)==0 and active_tokens(u)==2,"%s %s events=%d activeTokens=%d"%(s,err(j),nev(u),active_tokens(u)))
# QA-02 TOCTOU: concurrent commit of the same change -> writer must see fresh row (no stale write / no duplicate event)
u=T(tokens=2); res=[None]
p=holder(u,None); th=threading.Thread(target=lambda: res.__setitem__(0,patch(u,{"status":"LOCKED"},tok=A))); th.start(); time.sleep(2.0)
finish(p,"UPDATE identity.users SET status='LOCKED', updated_at='2026-12-21T00:00:00Z' WHERE id='%s'; UPDATE identity.refresh_tokens SET revoked_at=now() WHERE user_id='%s';"%(u,u)); th.join(40)
s,h,j,t=res[0]; rec("QA-02 TOCTOU: row already LOCKED by other commit -> no-op, rs=0, no event",s==200 and j["data"]["revokedSessions"]==0 and j["data"]["status"]=="LOCKED" and nev(u)==0 and j["data"]["updatedAt"]=="2026-12-21T00:00:00Z","%s rs=%s events=%d updatedAt=%s"%(s,j["data"]["revokedSessions"],nev(u),j["data"]["updatedAt"]))
# QA-03 TOCTOU: invalid body while row locked -> 400 immediately (no 404/lock involvement), then fine
u=T(); t0=time.time(); p=holder(u,None); s,h,j,t=patch(u,{"status":"FOO"},tok=A); dt=time.time()-t0; finish(p,"")
rec("QA-03 invalid body does not wait for row lock",(s,err(j))==(400,"VALIDATION_ERROR") and dt<5,"%s %s %.1fs"%(s,err(j),dt))
# QA-04 rollback with 3 tokens: event insert fails -> nothing changes, no rs
sql("""CREATE OR REPLACE FUNCTION public.qa_fail() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN RAISE EXCEPTION 'qa injected failure'; END $$;""")
u=T(tokens=3); r0=row(u); sql("CREATE TRIGGER qa_ev_fail BEFORE INSERT ON identity.user_security_events FOR EACH ROW EXECUTE FUNCTION public.qa_fail()")
s,h,j,t=patch(u,{"email":"rb@qa41.test","status":"LOCKED"},tok=A); sql("DROP TRIGGER qa_ev_fail ON identity.user_security_events")
rec("UV-25a event-insert failure rollback (3 tokens)",s==500 and "revokedSessions" not in t and "qa injected" not in t and row(u)==r0 and tokrows(u)=="3|0|3" and nev(u)==0,"%s %s row-unchanged=%s tokens=%s events=%d"%(s,err(j),row(u)==r0,tokrows(u),nev(u)))
u=T(tokens=3); r0=row(u); sql("CREATE TRIGGER qa_rt_fail BEFORE UPDATE ON identity.refresh_tokens FOR EACH ROW EXECUTE FUNCTION public.qa_fail()")
s,h,j,t=patch(u,{"status":"DISABLED","username":uname("rb")},tok=A); sql("DROP TRIGGER qa_rt_fail ON identity.refresh_tokens")
rec("UV-25b token-revoke failure rollback (3 tokens)",s==500 and "revokedSessions" not in t and row(u)==r0 and tokrows(u)=="3|0|3" and nev(u)==0,"%s %s row-unchanged=%s tokens=%s events=%d"%(s,err(j),row(u)==r0,tokrows(u),nev(u)))
u=T(tokens=3); r0=row(u); sql("CREATE TRIGGER qa_u_fail BEFORE UPDATE ON identity.users FOR EACH ROW EXECUTE FUNCTION public.qa_fail()")
s,h,j,t=patch(u,{"status":"LOCKED"},tok=A); sql("DROP TRIGGER qa_u_fail ON identity.users")
rec("UV-25c users-update failure rollback",s==500 and row(u)==r0 and tokrows(u)=="3|0|3" and nev(u)==0,"%s row-unchanged=%s tokens=%s"%(s,row(u)==r0,tokrows(u)))
s,h,j,t=patch(u,{"status":"LOCKED"},tok=A); rec("UV-25d works again after triggers dropped",s==200 and j["data"]["revokedSessions"]==3,"%s rs=%s"%(s,j["data"]["revokedSessions"]))
# QA-05 one family with 3 live tokens: token count vs family count
fam=str(uuid.uuid4()); u=T()
for _ in range(3): add_token_ex(u,family=fam)
s,h,j,t=patch(u,{"status":"LOCKED"},tok=A); e=events(u)
rec("QA-05 3 live tokens in ONE family -> revokedSessions counts tokens (3), not families (1)",s==200 and j["data"]["revokedSessions"]==3,"%s rs=%s event=%s"%(s,j["data"]["revokedSessions"],e[0][2]))
# QA-06 two families, one token each
u=T(tokens=2); s,h,j,t=patch(u,{"status":"DISABLED"},tok=A); rec("QA-06 two families x1 token -> 2",s==200 and j["data"]["revokedSessions"]==2,"%s"%j["data"]["revokedSessions"])
# UV-28 events scan
rows=sql("select metadata::text from identity.user_security_events where metadata is not null").split("\n")
bad=[r for r in rows if any(w in r.lower() for w in ["password","hash","bearer","eyj","refresh","token"])]
rec("UV-28a user_security_events metadata has no password/hash/token",not bad and len(rows)>50,"%d rows scanned, suspicious=%s"%(len(rows),bad[:2]))
print("\n%d PASS / %d FAIL"%(sum(1 for r in RES if r[1]),sum(1 for r in RES if not r[1])))
