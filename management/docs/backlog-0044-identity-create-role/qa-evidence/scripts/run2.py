import sys,os; sys.path.insert(0,os.path.dirname(os.path.abspath(__file__)))
from q import *
import time as T
DK=dict(os.environ,DOCKER_HOST="unix://"+os.path.expanduser("~/.kiri/run/docker.sock"))
def uc(p="QA"): return p+"_"+secrets.token_hex(4).upper()
def post(body,tok=ADMIN,**kw): return call(P,"POST",tok=tok,body=body,**kw)
def n_roles(c): return int(sql("select count(*) from identity.roles where upper(code)='%s'"%c.upper()))
def n_ev(c): return int(sql("select count(*) from identity.user_security_events where event_type='ROLE_CREATED' and metadata->>'roleCode'='%s'"%c.upper()))
def race(code_fn,n,rnd):
    codes=[code_fn(i) for i in range(n)]; res=[None]*n; bar=threading.Barrier(n)
    def w(i):
        bar.wait(); res[i]=post({"code":codes[i],"name":"race %d"%i})
    ts=[threading.Thread(target=w,args=(i,)) for i in range(n)]
    [t.start() for t in ts]; [t.join() for t in ts]
    return res
tot=0; bad_=[]
for kind in ["same","case-variants","padded-variants"]:
    for n in [2,4,8,16,16,16]:
        for rnd in range(3):
            base=uc("RACE")
            if kind=="same": fn=lambda i,b=base:b
            elif kind=="case-variants": fn=lambda i,b=base:(b.lower() if i%2 else b) if i%3 else b.title()
            else: fn=lambda i,b=base:(" "*(i%3))+(b.lower() if i%2 else b)+(" "*(i%2))
            res=race(fn,n,rnd); st=sorted(r[0] for r in res); codes=[err(r[2]) for r in res if r[0]!=201]
            ok=st.count(201)==1 and st.count(409)==n-1 and all(c=="ROLE_CODE_ALREADY_EXISTS" for c in codes) and n_roles(base)==1 and n_ev(base)==1
            tot+=1
            if not ok: bad_.append((kind,n,rnd,st,codes))
            print(("ok  " if ok else "BAD ")+"race %s n=%d round=%d statuses=%s"%(kind,n,rnd,{s:st.count(s) for s in set(st)}),flush=True)
rec("XC-20 race: %d rounds (same/case/padded, 2-16 threads): always exactly one 201, rest 409, no 5xx, 1 role, 1 audit"%tot,not bad_,"bad=%s"%bad_)
# race of different codes in parallel (no false 409)
res=[None]*16; bar=threading.Barrier(16); cs=[uc("PAR") for _ in range(16)]
def w2(i): bar.wait(); res[i]=post({"code":cs[i],"name":"p"})
ts=[threading.Thread(target=w2,args=(i,)) for i in range(16)]; [t.start() for t in ts]; [t.join() for t in ts]
rec("QA-11 16 parallel distinct codes -> all 201",all(r[0]==201 for r in res),str(sorted(r[0] for r in res)))
# race vs soft-delete: create after row exists soft-deleted concurrently
# ---- XC-22 rollback triggers
sql("""create or replace function qa44_fail() returns trigger language plpgsql as $$ begin raise exception 'qa44 forced failure'; end $$;""")
for nm,tbl,when in [("audit insert","identity.user_security_events","new.event_type='ROLE_CREATED'"),("role insert","identity.roles","new.code like 'TRIG\\_%'")]:
    sql("drop trigger if exists qa44_t on %s"%tbl)
    sql("create trigger qa44_t before insert on %s for each row when (%s) execute function qa44_fail()"%(tbl,when))
    c=uc("TRIG"); r0=int(sql("select count(*) from identity.roles")); e0=int(sql("select count(*) from identity.user_security_events"))
    r=post({"code":c,"name":"n"})
    env_ok=r[0]==500 and err(r[2])=="INTERNAL_SERVER_ERROR" and set(r[2])=={"success","error","timestamp"} and not re.search(r"qa44|insert|sql|postgres|exception|jdbc|hibernate|\bat \w+\.",r[3],re.I)
    rec("XC-22 trigger on %s: 500 envelope, no leak"%nm,env_ok,"%s %s body=%s"%(r[0],err(r[2]),r[3][:200]))
    rec("XC-22 trigger on %s: rollback (no role, no audit, counts unchanged)"%nm,n_roles(c)==0 and n_ev(c)==0 and int(sql("select count(*) from identity.roles"))==r0 and int(sql("select count(*) from identity.user_security_events"))==e0,"roles %s->%s events %s->%s"%(r0,sql("select count(*) from identity.roles"),e0,sql("select count(*) from identity.user_security_events")))
    sql("drop trigger qa44_t on %s"%tbl)
    r=post({"code":c,"name":"n"}); rec("XC-22 after dropping %s trigger: same code -> 201"%nm,r[0]==201 and n_roles(c)==1 and n_ev(c)==1,"%s"%r[0])
# fail audit AFTER role insert only for conflicts? trigger on both at once
sql("create trigger qa44_t after insert on identity.roles for each row when (new.code like 'AFT\\_%') execute function qa44_fail()")
c=uc("AFT"); r=post({"code":c,"name":"n"}); rec("XC-22 AFTER-insert role trigger failure -> 500, rollback",r[0]==500 and n_roles(c)==0 and n_ev(c)==0,"%s"%r[0]); sql("drop trigger qa44_t on identity.roles")
# failing trigger during race: all 500 or 409, still no rows
sql("create trigger qa44_t before insert on identity.user_security_events for each row when (new.event_type='ROLE_CREATED') execute function qa44_fail()")
base=uc("RTRG"); res=race(lambda i:base,8,0); rec("QA-12 race with failing audit trigger: no 2xx, no rows",all(r[0] in(500,409) for r in res) and n_roles(base)==0 and n_ev(base)==0,str(sorted(r[0] for r in res)))
sql("drop trigger qa44_t on identity.user_security_events"); sql("drop function qa44_fail()")
r=post({"code":base,"name":"n"}); rec("QA-12 after cleanup -> 201",r[0]==201,"%s"%r[0])
# ---- XC-28 statements
def pgl(since): return subprocess.run(["docker","logs","--since",since,os.environ.get("QA_PGC","qa44-pg")],capture_output=True,text=True,env=DK)
sql("alter system set log_statement='all'"); sql("select pg_reload_conf()"); T.sleep(1)
def stmts(fn):
    t0=datetime.datetime.utcnow().strftime("%Y-%m-%dT%H:%M:%S"); T.sleep(1.1); fn(); T.sleep(1.5)
    l=pgl(t0); out=[x for x in (l.stderr+l.stdout).split("\n") if ("statement:" in x or "execute" in x) and "pg_reload_conf" not in x and "docker" not in x]
    return out
V=lambda: {"code":uc("STM"),"name":"n"}
DBSTAFF=jwt(["order:read","order:update","product:read"],["STAFF"])
cases={"no token":lambda:post(V(),tok=""),"garbage token":lambda:post(V(),tok="x.y.z"),"STAFF 403":lambda:post(V(),tok=DBSTAFF),"CUSTOMER 403":lambda:post(V(),tok=CUST),"role:read only 403":lambda:post(V(),tok=ONLYREAD),"no header":lambda:call(P,"POST",body=V(),hdr=False),"405 PUT admin":lambda:call(P,"PUT",body={}),
 "ADMIN broken json 400":lambda:post("{x",ctype="application/json"),"ADMIN validation 400":lambda:post({"code":"a","name":""}),"ADMIN unsupported 400":lambda:post({"code":"ABCDE","name":"n","isSystem":True}),"ADMIN wrong type 400":lambda:post({"code":1,"name":"n"})}
LF=open("ev/run2-pgstmts.txt","w")
for nm,fn in cases.items():
    s=stmts(fn); touch=[x for x in s if re.search(r"identity\.roles|\broles\b|user_security_events",x)]
    LF.write("== %s: total=%d touching roles/events=%d\n"%(nm,len(s),len(touch))); [LF.write("   "+x[:300]+"\n") for x in touch]
    rec("XC-28 %s: 0 statements touching roles/audit"%nm,len(touch)==0,"stmts=%d"%len(touch))
c=uc("STM"); s=stmts(lambda:post({"code":c,"name":"n"})); LF.write("== ADMIN 201 create: %d stmts\n"%len(s)); [LF.write("   "+x[:400]+"\n") for x in s]
rec("QA-13 successful create statements recorded (see run2-pgstmts.txt)",len(s)>=3,"stmts=%d"%len(s))
s=stmts(lambda:post({"code":c,"name":"n"})); LF.write("== ADMIN 409 duplicate: %d stmts\n"%len(s)); [LF.write("   "+x[:400]+"\n") for x in s]
rec("XC-15 409 path writes nothing (no insert statements)",not any(re.search(r"insert into",x,re.I) for x in s),"stmts=%d"%len(s))
LF.close(); sql("alter system reset log_statement"); sql("select pg_reload_conf()")
print("\nSUMMARY",sum(1 for r in RES if r[1]),"pass",sum(1 for r in RES if not r[1]),"fail")
