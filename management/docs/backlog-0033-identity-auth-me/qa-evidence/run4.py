from qa import *
import time,subprocess
ME="/api/v1/auth/me"
u=uid("qa_user01"); T=jwt(claims(u))
def show(tag,r,t0=None): print(tag,r[0],r[3][:300], ("elapsed %.1fs"%(time.time()-t0) if t0 else ""))
show("warm",req("GET",ME,T)); show("warm2",req("GET",ME,T))
subprocess.run(["docker","stop","qa33-pg"],capture_output=True)
for i in range(4):
    t0=time.time(); show(f"DB down #{i+1}",req("GET",ME,T),t0)
t0=time.time(); show("DB down logout",req("POST","/api/v1/auth/logout",T),t0)
subprocess.run(["docker","start","qa33-pg"],capture_output=True)
for i in range(30):
    time.sleep(2); r=req("GET",ME,T)
    if r[0]==200: print("recovered after",(i+1)*2,"s"); break
    print("poll",r[0],r[3][:100])
