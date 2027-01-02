import os,random,subprocess
exec(open(os.environ["H"]).read())
from concurrent.futures import ThreadPoolExecutor
def par(fns):
    bar=threading.Barrier(len(fns)); out=[None]*len(fns)
    def run(k):
        bar.wait(); t=time.time()
        try: out[k]=fns[k]()
        except Exception as e: out[k]=(-1,None,None,str(e).encode())
    th=[threading.Thread(target=run,args=(k,)) for k in range(len(fns))]
    [t.start() for t in th]; [t.join() for t in th]; return out
# XRD-22
tot={}; bad=[]
for n in [2,4,8,16]:
    for rnd in range(10):
        i,c=newrole(2); v0=int(dbrole(i).split("|")[1]); e0=ev(i)
        res=par([(lambda i=i: dele(i)) for _ in range(n)])
        codes=sorted((r[0],err(r[2])) for r in res); n200=sum(1 for r in res if r[0]==200)
        for r in res: tot[(r[0],err(r[2]))]=tot.get((r[0],err(r[2])),0)+1
        d=dbrole(i).split("|"); ok=n200==1 and all(r[0] in (200,404,409) and (r[0]!=409 or err(r[2])=="ROLE_DELETE_CONFLICT") for r in res) and int(d[1])==v0+1 and ev(i)==1 and d[0]=="t" and all(x[-1]!="N" for x in rp(i).split(","))
        if not ok: bad.append((n,rnd,codes,d,ev(i)))
rec("XRD-22",not bad,f"2/4/8/16 threads x10 rounds = 40 rounds; totals {tot}; failing rounds={bad}")
# XRD-23 DELETE vs PATCH
tot={}; bad=[]; fin={"patch200":0}
for rnd in range(40):
    i,c=newrole(2); v0=int(dbrole(i).split("|")[1])
    fns=[lambda i=i: dele(i)]+[(lambda i=i,k=k: req("PATCH","/roles/"+i,T_ADMIN,{"name":"P%d"%k})) for k in range(3)]
    if rnd%2: fns=fns[::-1]
    res=par(fns)
    labels=[("D" if f is fns[0] else "P") for f in fns]
    dres=[r for r in res if r[1] is not None and False]
    # identify by index
    dr=[res[k] for k,f in enumerate(fns) if k==(0 if rnd%2==0 else len(fns)-1)][0]
    pr=[res[k] for k in range(len(fns)) if k!=(0 if rnd%2==0 else len(fns)-1)]
    for r in res: tot[(r[0],err(r[2]))]=tot.get((r[0],err(r[2])),0)+1
    n_p200=sum(1 for r in pr if r[0]==200)
    d=sql(f"select deleted_at is not null,version,deleted_at=updated_at,name from identity.roles where id='{i}'").split("|")
    updates=int(sql(f"select count(*) from identity.user_security_events where event_type='ROLE_UPDATED' and metadata->>'roleId'='{i}'"))
    # ROLE_UPDATED events after ROLE_DELETED event?
    late=sql(f"select count(*) from identity.user_security_events u where event_type='ROLE_UPDATED' and metadata->>'roleId'='{i}' and created_at> (select min(created_at) from identity.user_security_events where event_type='ROLE_DELETED' and metadata->>'roleId'='{i}')")
    ok=dr[0]==200 and all(r[0] in (200,409,404) and (r[0]!=409 or err(r[2])=="ROLE_UPDATE_CONFLICT") for r in pr) and d[0]=="t" and int(d[1])==v0+n_p200+1 and d[2]=="t" and ev(i)==1 and updates==n_p200 and late=="0"
    fin["patch200"]+=n_p200
    if not ok: bad.append((rnd,[(r[0],err(r[2])) for r in res],d,updates,late))
rec("XRD-23",not bad,f"40 rounds (1 DELETE vs 3 PATCH); totals {tot}; PATCH 200 total {fin['patch200']}; version==v0+patch200+1, ROLE_UPDATED==patch200, deleted_at==updated_at (no write after deletion); failing={bad}")

# XRD-23b staggered: single PATCH vs DELETE with random offsets so PATCH sometimes wins first
tot={}; bad=[]; pw=0
for rnd in range(40):
    i,c=newrole(2); v0=int(dbrole(i).split("|")[1]); box={}
    off=random.choice([0,0.005,0.01,0.02,0.04,0.08,0.15]); dfirst=rnd%2==0
    def Dd():
        if not dfirst: time.sleep(off)
        box["d"]=dele(i)
    def Pp():
        if dfirst: time.sleep(off)
        box["p"]=req("PATCH","/roles/"+i,T_ADMIN,{"name":"S%d"%rnd})
    a=threading.Thread(target=Dd); b=threading.Thread(target=Pp); a.start(); b.start(); a.join(); b.join()
    d,pr=box["d"],box["p"]; tot[(pr[0],err(pr[2]))]=tot.get((pr[0],err(pr[2])),0)+1
    r=sql(f"select deleted_at is not null,version,deleted_at=updated_at from identity.roles where id='{i}'").split("|")
    p200=1 if pr[0]==200 else 0; pw+=p200
    ok=d[0]==200 and pr[0] in (200,409,404) and (pr[0]!=409 or err(pr[2])=="ROLE_UPDATE_CONFLICT") and r[0]=="t" and int(r[1])==v0+p200+1 and r[2]=="t" and ev(i)==1
    if not ok: bad.append((rnd,off,dfirst,d[0],pr[0],err(pr[2]),r))
rec("XRD-23 staggered",not bad,f"40 rounds single PATCH vs DELETE, random offsets; DELETE always 200; PATCH outcomes {tot}; PATCH won first in {pw}; failing={bad}")
# XRD-24 simulated assign
def simassign(i,u,hold=0.0,out=None):
    script=f"""begin;
select id from identity.roles where id='{i}' for update;
select pg_sleep({hold});
insert into identity.user_roles(user_id,role_id) select '{u}','{i}' where exists(select 1 from identity.roles where id='{i}' and deleted_at is null);
commit;"""
    return sql(script,stdin=True)
bad=[]; stats={"assign_first":0,"delete_first":0}
for rnd in range(40):
    i,c=newrole(1); u=mkuser("qasim")
    delay=random.choice([0,0.1,0.2,0.3,0.4,0.5,0.7])
    box={}
    def A(): box["a"]=simassign(i,u,hold=random.choice([0,0.3,0.6]))
    def D(): time.sleep(delay); box["d"]=dele(i)
    ta=threading.Thread(target=A); td=threading.Thread(target=D); ta.start(); td.start(); ta.join(); td.join()
    d=box["d"]; ins=int(sql(f"select count(*) from identity.user_roles where role_id='{i}' and deleted_at is null")); dele_ok=sql(f"select deleted_at is not null from identity.roles where id='{i}'")=="t"
    if d[0]==409 and err(d[2])=="ROLE_IN_USE": stats["assign_first"]+=1; ok=ins==1 and not dele_ok and ev(i)==0
    elif d[0]==200: stats["delete_first"]+=1; ok=ins==0 and dele_ok and ev(i)==1
    else: ok=False
    if not ok: bad.append((rnd,delay,d[0],err(d[2]),ins,dele_ok,box["a"]))
viol=sql("select count(*) from identity.user_roles ur join identity.roles r on r.id=ur.role_id join identity.users u on u.id=ur.user_id where ur.deleted_at is null and r.deleted_at is not null and u.deleted_at is null")
rec("XRD-24 random race",not bad and viol=="0",f"40 rounds: {stats}; failing={bad}; active user_roles pointing to deleted roles (whole DB, live users only) = {viol}")
# deterministic: assign holds lock 1.5s, DELETE arrives at +0.6s -> waits -> 409 ROLE_IN_USE
i,c=newrole(1); u=mkuser("qasim"); box={}
ta=threading.Thread(target=lambda: box.__setitem__("a",simassign(i,u,hold=1.5))); ta.start(); time.sleep(0.7); t0=time.time(); d=dele(i); el=time.time()-t0; ta.join()
rec("XRD-24 DELETE waits for assign lock",d[0]==409 and err(d[2])=="ROLE_IN_USE" and 0.4<el<3 and sql(f"select count(*) from identity.user_roles where role_id='{i}' and deleted_at is null")=="1" and dbrole(i).startswith("f"),f"DELETE waited {el:.2f}s then {d[0]} {err(d[2])}; role not deleted; user_roles=1")
# assign arrives after DELETE: sim sees deleted
i,c=newrole(1); u=mkuser("qasim"); chk("XRD-24 pre-delete",dele(i),200); simassign(i,u)
rec("XRD-24 assign after DELETE inserts nothing",sql(f"select count(*) from identity.user_roles where role_id='{i}'")=="0","0 user_roles rows")
# DELETE hold > lock_timeout
i,c=newrole(1); u=mkuser("qasim"); box={}
ta=threading.Thread(target=lambda: box.__setitem__("a",simassign(i,u,hold=6))); ta.start(); time.sleep(0.7); t0=time.time(); d=dele(i,timeout=30); el=time.time()-t0; ta.join()
rec("XRD-24 lock wait timeout",d[0]==409 and err(d[2])=="ROLE_DELETE_CONFLICT" and 2<el<5.5,f"{d[0]} {err(d[2])} after {el:.2f}s; msg={d[2]['error']['message'] if d[2] else None}")
rec("XRD-24 timeout leaves role/audit intact",dbrole(i).startswith("f") and ev(i)==0 and sql(f"select count(*) from identity.user_roles where role_id='{i}' and deleted_at is null")=="1","role not deleted, no audit")
# retry after assign released -> 409 ROLE_IN_USE
chk("XRD-24 after release",dele(i),409,"ROLE_IN_USE")
# XRD-25/26 rollback by triggers
sql("""create or replace function qa_fail() returns trigger language plpgsql as $$ begin raise exception 'qa forced failure'; end $$;""")
def snap(i): return (dbrole(i),rp(i),ur(i),ev(i))
for nm,tbl,trg,when in [("audit insert","identity.user_security_events","insert","new.event_type='ROLE_DELETED'"),("roles update","identity.roles","update","new.deleted_at is not null"),("role_permissions update","identity.role_permissions","update","new.deleted_at is not null")]:
    i,c=newrole(2); u=mkuser("qadeleted",deleted=True); assign(i,u); b=snap(i)
    sql(f"create trigger qa_t before {trg} on {tbl} for each row when ({when}) execute function qa_fail()")
    r=dele(i); logreq("XRD-25/26 "+nm,"DELETE","/roles/"+i,r)
    same=snap(i)==b
    sql(f"drop trigger qa_t on {tbl}")
    r2=dele(i)
    rec("XRD-25/26 "+nm,r[0]==500 and err(r[2])=="INTERNAL_SERVER_ERROR" and same and r2[0]==200 and "qa forced" not in r[3].decode() and "psql" not in r[3].decode().lower(),f"trigger -> {r[0]} {err(r[2])}; all state rolled back={same}; no internals in body={'qa forced' not in r[3].decode()}; after drop -> {r2[0]}")
rec("XRD-26 leftover triggers",sql("select count(*) from pg_trigger where tgname='qa_t'")=="0","dropped")
# XRD-29 statement counting
sql("select 'MARK_START_29'")
cases=[("no token",lambda: req("DELETE","/roles/"+i,None)),("bad token",lambda: req("DELETE","/roles/"+i,T_BADSIG)),("STAFF 403",lambda: dele(str(uuid.uuid4()),T_STAFF)),("INVALID_UUID",lambda: dele("abc")),("body",lambda: req("DELETE","/roles/"+str(uuid.uuid4()),T_ADMIN,raw="{}")),("no client id",lambda: req("DELETE","/roles/"+i,T_ADMIN,mid=False))]
for nm,f in cases:
    mk=f"MARK_{abs(hash(nm))%10**6}"; sql(f"select '{mk}a'"); f(); sql(f"select '{mk}b'")
    lg=subprocess.run(["docker","logs","qa0046-pg"],capture_output=True,text=True); t=lg.stdout+lg.stderr
    seg=t[t.rfind(mk+"a"):t.rfind(mk+"b")]
    st=[l for l in seg.split("\n") if "statement:" in l or "execute" in l]
    hit=[l for l in st if "roles" in l.lower() and mk not in l]
    rec("XRD-29 "+nm,len(hit)==0,f"{len(st)} SQL statements logged, touching roles: {len(hit)}")
# control: valid DELETE touches roles
mk="MARK_CTRL"; sql(f"select '{mk}a'"); j,_=newrole(0); sql(f"select '{mk}c'"); dele(j); sql(f"select '{mk}b'")
t=subprocess.run(["docker","logs","qa0046-pg"],capture_output=True,text=True); t=t.stdout+t.stderr; seg=t[t.rfind(mk+"c"):t.rfind(mk+"b")]
rec("XRD-29 control (valid DELETE does touch roles)",len([l for l in seg.split("\n") if "roles" in l.lower()])>0,"control statements touching roles: %d"%len([l for l in seg.split("\n") if "roles" in l.lower()]))
# XRD-30
fw=sql("select string_agg(version||':'||success||':'||checksum,',' order by installed_rank) from flyway_schema_history")
LOG.write("  flyway: "+fw+"\n")
rec("XRD-30",fw.count(":true:")==8 and ",9:" not in fw and sql("select max(version::int) from flyway_schema_history")=="8","flyway history V1..V8 all success, no V9: "+fw)
