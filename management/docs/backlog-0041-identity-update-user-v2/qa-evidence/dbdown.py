import sys; sys.path.insert(0,".")
from q import *
A=admin(str(uuid.uuid4())); u=mk(uname("dn"),tokens=2); r=row(u)
e=dict(os.environ,DOCKER_HOST="unix://"+os.path.expanduser("~/.kiri/run/docker.sock"))
subprocess.run(["docker","stop","qaq41-pg"],env=e,capture_output=True)
out=[]
for b in [{"email":"dn@qa41.test","status":"LOCKED"},{"status":"FOO"},{}]:
    t0=time.time(); s,h,j,t=patch(u,b,tok=A); out.append((json.dumps(b),s,err(j),round(time.time()-t0,1),"jdbc" in t or "postgres" in t.lower()))
print("DB STOPPED:",out)
subprocess.run(["docker","start","qaq41-pg"],env=e,capture_output=True); time.sleep(8)
for i in range(10):
    s,h,j,t=patch(u,{"email":"dn@qa41.test","status":"LOCKED"},tok=A)
    if s==200: break
    time.sleep(3)
print("AFTER RESTART:",s,err(j),j["data"]["revokedSessions"] if s==200 else None,"row-before-unchanged-until-ok:",r!=row(u),tokrows(u))
