from qa import *
import time
ME="/api/v1/auth/me"
u=uid("qa_user01"); T=jwt(claims(u))
def show(tag,r): print(tag,r[0],r[3][:400]); return r
# 500: break roles query
psql("alter table identity.user_roles rename column role_id to role_id_x")
r=show("500 test (renamed column)",req("GET",ME,T))
psql("alter table identity.user_roles rename column role_id_x to role_id")
show("restored",req("GET",ME,T))
# 500 via users table column
psql("alter table identity.users rename column phone to phone_x")
r2=show("500 test (users column)",req("GET",ME,T))
psql("alter table identity.users rename column phone_x to phone")
# 500 trigger: function that raises on select not possible; use view? use lock timeout: lock table
print("--- stop DB")
subprocess_run=__import__("subprocess").run
subprocess_run(["docker","stop","qa33-pg"],capture_output=True)
t0=time.time(); r3=show("503 test (DB stopped)",req("GET",ME,T)); print("elapsed",round(time.time()-t0,1))
r4=show("DB stopped, bad token still 401",req("GET",ME,"x.y.z"))
r5=show("DB stopped, expired",req("GET",ME,jwt(claims(u,exp=int(time.time())-5,iat=int(time.time())-900))))
r6=show("DB stopped, login",login("qa_user01"))
subprocess_run(["docker","start","qa33-pg"],capture_output=True)
for i in range(30):
    time.sleep(2)
    r=req("GET",ME,T)
    if r[0]==200: print("recovered after",(i+1)*2,"s"); break
    print("poll",r[0],r[3][:120])
