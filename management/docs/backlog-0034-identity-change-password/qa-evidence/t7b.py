from h import *
import sys
def up():
    subprocess.run(["docker","start","qa34-pg"],capture_output=True)
    for i in range(40):
        time.sleep(1)
        try: sql("select 1"); break
        except Exception: pass
    time.sleep(2)
def down(): subprocess.run(["docker","stop","qa34-pg"],capture_output=True)
BODY={"currentPassword":PW,"newPassword":"NewPassword456","confirmNewPassword":"NewPassword456"}
eps={"change-password":lambda t:call("POST","/api/v1/auth/change-password",BODY,token=t),
     "me":lambda t:call("GET","/api/v1/auth/me",token=t),
     "logout":lambda t:call("POST","/api/v1/auth/logout",token=t),
     "login":lambda t:call("POST","/api/v1/auth/login",{"identifier":"someone","password":PW})}
u,uid,toks=setup(1); tk=toks[0]
for name,fn in eps.items():
    for mode in ["immediate","after-pool-dead(wait 20s)"]:
        up()
        # warm pool
        for i in range(12): call("GET","/api/v1/auth/me",token=tk)
        down()
        if mode!="immediate": time.sleep(20)
        t0=time.time(); st,hd,j,b=eps[name](tk); dt=time.time()-t0
        st2,_,j2,_=eps[name](tk)
        print("%-16s %-26s first=%s %s (%.1fs) second=%s %s"%(name,mode,st,j and j.get("error",{}).get("code"),dt,st2,j2 and j2.get("error",{}).get("code")),flush=True)
up()
