import os; os.environ["QPORT"]="18096"
from h import *
import threading
out={}
u,uid,toks=setup(3)
st,_,j,_=cp(toks[0],PW,"NewPassword456"); out["revoke_ok"]=(st==200 and j["data"]["revokedSessions"]==3 and sql("select count(*) from identity.refresh_tokens where user_id='%s' and revoked_at is null"%uid)=="0")
u,uid,toks=setup(1)
st,_,j,_=cp(toks[0],"WrongPass1","NewPassword456"); out["wrongpw_401"]=st==401
for i in range(6): cp(toks[0],"WrongPass1","NewPassword456")
out["no_counter_or_lock"]=state(uid).split("|")[2]=="0" and state(uid).split("|")[3]=="ACTIVE"
out["no_event_on_wrong"]=events(uid)=="0"
okc=True
for r in range(4):
    u,uid,toks=setup(3); res=[None]*8
    def w(i): res[i]=cp(toks[i%3],PW,"Winner%02d-pass%d"%(i,r))[0]
    th=[threading.Thread(target=w,args=(i,)) for i in range(8)]; [x.start() for x in th]; [x.join() for x in th]
    okc&= res.count(200)==1 and events(uid)=="1"
out["concurrency_ok"]=okc
print(out)
