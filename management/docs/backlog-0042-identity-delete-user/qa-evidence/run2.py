import sys,os; sys.path.insert(0,os.path.dirname(os.path.abspath(__file__)))
from q import *
ROUNDS=int(os.environ.get("ROUNDS","40"))
def T(**k): return mk(uname(),**k)
def devt(u): return sql("select count(*) from identity.user_security_events where user_id='%s' and event_type='ACCOUNT_DELETED'"%u)
def ext(): return admin(str(uuid.uuid4()))
def admins(n):
    ids=[T(roles=("ADMIN",),tokens=2) for _ in range(n)]; neutralize_admins(ids); return ids
def isdel(u): return sql("select deleted_at is not null from identity.users where id='%s'"%u)=="t"
# XD-14: two deletes same user
for n in [2,6]:
    bad=[]; dist=[]
    for r in range(ROUNDS):
        u=T(tokens=3); res=par([(lambda: delete(u,tok=ext())) for _ in range(n)])
        ss=sorted(sig(x) for x in res); revs=[x[2]["data"]["revokedSessions"] for x in res if x[0]==200]
        dist.append(tuple(ss))
        if ss!=sorted([(200,None)]+[(404,"USER_NOT_FOUND")]*(n-1)) or revs!=[3] or devt(u)!="1" or tokrows(u)!="0|3|3": bad.append((r,ss,revs,devt(u),tokrows(u)))
    rec("XD-14 %d parallel deletes same user x%d"%(n,ROUNDS),not bad,"bad=%s dist=%s"%(bad[:3],dict(Counter(dist))))
# different users, sum
bad=[]
for r in range(15):
    us=[T(tokens=k) for k in (1,2,3,4)]; res=par([(lambda x=x: delete(x,tok=ext())) for x in us])
    if [x[0] for x in res]!=[200]*4 or [x[2]["data"]["revokedSessions"] for x in res]!=[1,2,3,4] or any(devt(x)!="1" for x in us): bad.append(r)
rec("XD-14b 4 parallel deletes different users revokedSessions exact x15",not bad,"bad=%s"%bad[:3])
# XD-23
for st in ["ACTIVE"]:
    dist=[];bad=[]
    for r in range(ROUNDS):
        a,b=admins(2); res=par([lambda:delete(b,tok=admin(a)),lambda:delete(a,tok=admin(b))])
        ss=sorted(sig(x) for x in res); aa=active_admins(); dist.append(tuple(ss))
        if ss!=[(200,None),(409,"LAST_ACTIVE_ADMIN_PROTECTED")] or aa!=1 or devt(a)+devt(b)!="1" if False else (ss!=[(200,None),(409,"LAST_ACTIVE_ADMIN_PROTECTED")] or aa!=1 or int(devt(a))+int(devt(b))!=1): bad.append((r,ss,aa))
    rec("XD-23 2 ADMIN delete each other x%d"%ROUNDS,not bad,"bad=%s dist=%s"%(bad[:3],dict(Counter(dist))))
dist=[];bad=[]
for r in range(ROUNDS):
    a,b,c=admins(3); res=par([lambda:delete(b,tok=admin(a)),lambda:delete(c,tok=admin(b)),lambda:delete(a,tok=admin(c))])
    ss=sorted(sig(x) for x in res); aa=active_admins(); dist.append(tuple(ss)); nd=sum(isdel(x) for x in (a,b,c))
    if any(x[0]==500 for x in ss) or aa!=1 or sum(1 for x in ss if x[0]==200)!=2 or nd!=2: bad.append((r,ss,aa,nd))
rec("XD-23b 3 ADMIN cyclic delete x%d (2x200 + 409, 1 ADMIN left)"%ROUNDS,not bad,"bad=%s dist=%s"%(bad[:3],dict(Counter(dist))))
dist=[];bad=[]
for r in range(ROUNDS):
    a,b,c=admins(3); res=par([lambda:delete(a,tok=ext()),lambda:delete(b,tok=ext()),lambda:delete(c,tok=ext())])
    ss=sorted(sig(x) for x in res); aa=active_admins(); dist.append(tuple(ss)); nd=sum(isdel(x) for x in (a,b,c))
    if ss!=[(200,None),(200,None),(409,"LAST_ACTIVE_ADMIN_PROTECTED")] or aa!=1 or nd!=2: bad.append((r,ss,aa,nd))
rec("XD-23c external callers delete all 3 ADMIN x%d"%ROUNDS,not bad,"bad=%s dist=%s"%(bad[:3],dict(Counter(dist))))
dist=[];bad=[]
for r in range(15):
    ids=admins(5); jobs=[]
    for k in range(5):
        jobs.append(lambda k=k:delete(ids[(k+1)%5],tok=admin(ids[k])))
        jobs.append(lambda k=k:delete(ids[k],tok=ext()))
    res=par(jobs); ss=[sig(x) for x in res]; aa=active_admins()
    if any(x[0]==500 for x in ss) or aa<1 or sum(isdel(x) for x in ids)!=4 and aa!=1 and False: bad.append((r,Counter(ss),aa))
    if aa<1: bad.append((r,"zero admins"))
    dist.append((sum(isdel(x) for x in ids),aa))
rec("XD-23d 5 ADMIN, 10 threads x15 (>=1 ADMIN ACTIVE, no 500)",not bad,"bad=%s (deleted,activeAdmins) dist=%s"%(bad[:3],dict(Counter(dist))))
# XD-25: delete vs lock by different callers
dist=[];bad=[]
for r in range(ROUNDS):
    a,b=admins(2); res=par([lambda:delete(a,tok=ext()),lambda:patch(b,{"status":"LOCKED"},tok=ext())])
    ss=sorted(sig(x) for x in res); aa=active_admins(); dist.append(tuple(ss))
    if ss!=[(200,None),(409,"LAST_ACTIVE_ADMIN_PROTECTED")] or aa!=1: bad.append((r,ss,aa))
rec("XD-25 delete A vs lock B (2 ADMIN) x%d"%ROUNDS,not bad,"bad=%s dist=%s"%(bad[:3],dict(Counter(dist))))
dist=[];bad=[]
for r in range(ROUNDS):
    a,b=admins(2); res=par([lambda:delete(a,tok=ext()),lambda:patch(a,{"status":"DISABLED"},tok=ext()),lambda:patch(b,{"status":"LOCKED"},tok=ext()),lambda:delete(b,tok=ext())])
    ss=[sig(x) for x in res]; aa=active_admins(); dist.append(tuple(sorted(ss)))
    if any(x[0]==500 for x in ss) or aa<1: bad.append((r,ss,aa))
rec("XD-25b 4 mixed ops over 2 ADMIN x%d (>=1 ADMIN ACTIVE, no 500)"%ROUNDS,not bad,"bad=%s dist=%s"%(bad[:3],dict(Counter(dist))))
# XD-38 / lost update: delete vs patch same user
for fld in ["email","username","status"]:
    dist=[];bad=[]
    for r in range(ROUNDS):
        u=T(tokens=2); v={"email":"lu.%s@qa42.test"%secrets.token_hex(4),"username":uname("lu"),"status":"LOCKED"}[fld]
        res=par([lambda:delete(u,tok=ext()),lambda:patch(u,{fld:v},tok=ext())])
        d_,p_=res; ok=d_[0]==200 and p_[0] in(200,404) and (p_[0]==200 or err(p_[2])=="USER_NOT_FOUND")
        evs=[e[0] for e in events(u)]; row_=sql("select deleted_at is not null from identity.users where id='%s'"%u)
        tk=tokrows(u)
        if not ok or row_!="t" or evs.count("ACCOUNT_DELETED")!=1 or tk.split("|")[0]!="0": bad.append((r,sig(d_),sig(p_),evs,tk))
        dist.append((d_[0],p_[0],p_[2]["data"]["revokedSessions"] if p_[0]==200 and fld=="status" else None))
    rec("XD-38 DELETE vs PATCH %s same user x%d"%(fld,ROUNDS),not bad,"bad=%s dist=%s"%(bad[:3],dict(Counter(dist))))
# delete vs delete+patch triple
bad=[]
for r in range(20):
    u=T(tokens=2); res=par([lambda:delete(u,tok=ext()),lambda:patch(u,{"status":"LOCKED"},tok=ext()),lambda:delete(u,tok=ext()),lambda:patch(u,{"email":"t3.%s@qa42.test"%secrets.token_hex(4)},tok=ext())])
    ss=[sig(x) for x in res]
    if any(x[0]==500 for x in ss) or sum(1 for x in res[0:3:2] if x[0]==200)!=1 or devt(u)!="1" or tokrows(u).split("|")[0]!="0": bad.append((r,ss,devt(u)))
rec("XD-38b 2 deletes + 2 patches same user x20",not bad,"bad=%s"%bad[:3])
print("\nSUMMARY",sum(1 for r in RES if r[1]),"pass",sum(1 for r in RES if not r[1]),"fail")
