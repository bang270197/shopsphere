import sys,os; sys.path.insert(0,os.path.dirname(os.path.abspath(__file__)))
from q import *
import time as T
DK=dict(os.environ,DOCKER_HOST="unix://"+os.path.expanduser("~/.kiri/run/docker.sock"))
def uc(p="QA"): return p+"_"+secrets.token_hex(4).upper()
def post(body,tok=ADMIN,**kw): return call(P,"POST",tok=tok,body=body,**kw)
PGC=os.environ.get("QA_PGC","qa44-pg")
# 409 statements, clean window
c=uc("S409"); post({"code":c,"name":"n"}); T.sleep(3)
sql("alter system set log_statement='all'"); sql("select pg_reload_conf()"); T.sleep(1)
t0=datetime.datetime.now(datetime.timezone.utc).strftime("%Y-%m-%dT%H:%M:%S"); T.sleep(1.2)
r=post({"code":c.lower(),"name":"n"}); T.sleep(1.5)
l=subprocess.run(["docker","logs","--since",t0,PGC],capture_output=True,text=True,env=DK); ls=[x for x in (l.stderr+l.stdout).split("\n") if "statement:" in x or "execute" in x]
open("ev/run3-pgstmts-409.txt","w").write("\n".join(x[:300] for x in ls)+"\n")
rec("XC-15 409 path: only existence select + ROLLBACK (no insert)",r[0]==409 and not any(re.search("insert into",x,re.I) for x in ls) and any("select exists" in x for x in ls),"%s stmts=%d"%(r[0],len(ls)))
sql("alter system reset log_statement"); sql("select pg_reload_conf()")
# XC-24 DB stopped
subprocess.run(["docker","stop",PGC],env=DK,capture_output=True); T.sleep(2)
r=post({"code":uc("DOWN"),"name":"n"}); rec("XC-24 DB down: 503/500 envelope, no internals",r[0] in(503,500) and set(r[2] or {})=={"success","error","timestamp"} and not re.search(r"jdbc|postgres|hikari|sql|connection|\bat \w+\.",r[3],re.I),"%s %s %s"%(r[0],err(r[2]),r[3][:160]))
r=post({"code":uc("DOWN"),"name":"n"},tok=""); rec("XC-24 DB down: 401 still",r[0]==401,"%s"%r[0])
r=post({"code":uc("DOWN"),"name":"n"},tok=CUST); rec("XC-24 DB down: 403 still",r[0]==403,"%s"%r[0])
r=post({"code":"a","name":""}); rec("XC-24 DB down: validation 400 still",r[0]==400,"%s %s"%(r[0],err(r[2])))
subprocess.run(["docker","start",PGC],env=DK,capture_output=True)
for i in range(30):
    T.sleep(2)
    try: sql("select 1"); break
    except Exception: pass
T.sleep(3); c=uc("UP"); r=post({"code":c,"name":"n"}); rec("XC-24 DB back: create works again",r[0]==201,"%s"%r[0])
print("\nSUMMARY",sum(1 for r in RES if r[1]),"pass",sum(1 for r in RES if not r[1]),"fail")
