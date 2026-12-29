import sys; sys.path.insert(0,".")
from q import *
A=admin(str(uuid.uuid4())); bad=[]; dist=Counter()
for r in range(40):
    u=mk(uname("lu")); tk=r%2
    if tk:
        for _ in range(3): add_token_ex(u)
    em="lu.%s@qa41.test"%secrets.token_hex(4); un=uname("lun")
    res=par([lambda:patch(u,{"email":em},tok=A),lambda:patch(u,{"username":un},tok=A),lambda:patch(u,{"status":"LOCKED"},tok=A)])
    cur=row(u).split("|"); ok=all(x[0]==200 for x in res) and cur[1]==em and cur[0]==un and cur[2]=="LOCKED" and nev(u)==3
    rs=sum(x[2]["data"]["revokedSessions"] for x in res if x[0]==200)
    if not ok or rs!=(3 if tk else 0): bad.append((r,[sig(x) for x in res],cur,nev(u),rs))
    dist[ok]+=1
rec("QA-07 lost-update race: email + username + lock in parallel on one user x40",not bad,"bad=%s dist=%s"%(bad[:2],dict(dist)))
print("\n%d PASS / %d FAIL"%(sum(1 for r in RES if r[1]),sum(1 for r in RES if not r[1])))
