import sys; sys.path.insert(0,"<scratchpad>/q41/s")
from q import *
from collections import Counter
def par(jobs):
    b=threading.Barrier(len(jobs)); res=[None]*len(jobs)
    def w(i,f):
        b.wait(); res[i]=f()
    th=[threading.Thread(target=w,args=(i,f)) for i,f in enumerate(jobs)]
    [t.start() for t in th]; [t.join() for t in th]; return res
def sig(r): return (r[0],err(r[2]))
ROUNDS=int(os.environ.get("ROUNDS","40"))
# --- UU-40 same username / same email
for field in ["username","email"]:
    dist=[]; fails=[]
    for r in range(ROUNDS):
        u1=mk(uname("r1"));u2=mk(uname("r2")); val=("rc_%s_%d"%(secrets.token_hex(3),r)) if field=="username" else ("rc.%s.%d@qa40.test"%(secrets.token_hex(3),r))
        v2=val.upper() if field=="username" else val.upper()
        res=par([lambda:patch(u1,{field:val}),lambda:patch(u2,{field:v2})])
        ss=sorted(sig(x) for x in res); dist.append(tuple(ss))
        exp=[(200,None),(409,"USERNAME_ALREADY_EXISTS" if field=="username" else "EMAIL_ALREADY_EXISTS")]
        n_with=int(sql("select count(*) from identity.users where lower(%s)=lower('%s')"%(field,val)))
        if ss!=sorted(exp) or n_with!=1: fails.append((r,ss,n_with))
    from collections import Counter
    rec("UU-40 race same %s (%d rounds)"%(field,ROUNDS),not fails,"fails=%s dist=%s"%(fails[:3],dict(Counter(dist))))
# 6 parallel to same username across 6 users
fails=[]
for r in range(15):
    us=[mk(uname("m")) for _ in range(6)]; val="mm_%s"%secrets.token_hex(4)
    res=par([ (lambda x=x: patch(x,{"username":val if i%2 else val.upper()})) for i,x in enumerate(us)])
    c=Counter(sig(x) for x in res)
    if c.get((200,None))!=1 or c.get((409,"USERNAME_ALREADY_EXISTS"))!=5: fails.append((r,dict(c)))
rec("UU-40b 6 parallel same username x15",not fails,"fails=%s"%fails[:3])
# --- UU-38 two admins lock each other
def admins(n):
    ids=[mk(uname("ad"),roles=("ADMIN",),tokens=1) for _ in range(n)]; neutralize_admins(ids); return ids
def reset(ids):
    for i in ids: sql("update identity.users set status='ACTIVE' where id='%s'"%i)
for st in ["LOCKED","DISABLED"]:
    a,b=admins(2); dist=[]; bad=[]
    for r in range(ROUNDS):
        reset([a,b])
        res=par([lambda:patch(b,{"status":st},tok=admin(a)),lambda:patch(a,{"status":st},tok=admin(b))])
        ss=sorted(sig(x) for x in res); dist.append(tuple(ss)); aa=active_admins()
        if ss!=[(200,None),(409,"LAST_ACTIVE_ADMIN_PROTECTED")] or aa!=1: bad.append((r,ss,aa))
    rec("UU-38 2 ADMIN lock each other (%s) x%d"%(st,ROUNDS),not bad,"bad=%s dist=%s"%(bad[:3],dict(Counter(dist))))
# 3 admins cyclic
a,b,c=admins(3); dist=[]; bad=[]
for r in range(ROUNDS):
    reset([a,b,c])
    res=par([lambda:patch(b,{"status":"LOCKED"},tok=admin(a)),lambda:patch(c,{"status":"LOCKED"},tok=admin(b)),lambda:patch(a,{"status":"LOCKED"},tok=admin(c))])
    ss=sorted(sig(x) for x in res); dist.append(tuple(ss)); aa=active_admins()
    if any(x[0]==500 for x in ss) or aa<1 or sum(1 for x in ss if x[0]==200)!=2: bad.append((r,ss,aa))
rec("UU-38b 3 ADMIN cyclic lock x%d (expect 2x200,1x409, 1 ADMIN left)"%ROUNDS,not bad,"bad=%s dist=%s"%(bad[:3],dict(Counter(dist))))
# 3 admins, two lock same one + third lock... : all 3 locked by external STAFF-callers
dist=[]; bad=[]
for r in range(ROUNDS):
    reset([a,b,c]); stf=lambda:admin(str(uuid.uuid4()))
    res=par([lambda:patch(a,{"status":"LOCKED"},tok=stf()),lambda:patch(b,{"status":"DISABLED"},tok=stf()),lambda:patch(c,{"status":"LOCKED"},tok=stf())])
    ss=sorted(sig(x) for x in res); dist.append(tuple(ss)); aa=active_admins()
    if any(x[0]==500 for x in ss) or aa!=1 or sum(1 for x in ss if x[0]==200)!=2: bad.append((r,ss,aa))
rec("UU-38c 3 external callers lock/disable all 3 ADMIN x%d"%ROUNDS,not bad,"bad=%s dist=%s"%(bad[:3],dict(Counter(dist))))
# 5 admins, 5 threads each locking next + 5 more threads same targets (10 threads)
ids=admins(5); dist=[]; bad=[]
for r in range(20):
    reset(ids)
    jobs=[]
    for k in range(5): 
        jobs.append(lambda k=k:patch(ids[(k+1)%5],{"status":"LOCKED"},tok=admin(ids[k])))
        jobs.append(lambda k=k:patch(ids[k],{"status":"DISABLED"},tok=admin(str(uuid.uuid4()))))
    res=par(jobs); ss=[sig(x) for x in res]; aa=active_admins()
    if any(x[0]==500 for x in ss) or aa<1: bad.append((r,Counter(ss),aa))
    dist.append((sum(1 for x in ss if x[0]==200),aa))
rec("UU-38d 5 ADMIN, 10 threads x20 (invariant >=1 ADMIN ACTIVE, no 500)",not bad,"bad=%s (200s,activeAdmins) dist=%s"%(bad[:3],dict(Counter(dist))))
# mixed: lock last admin vs change email/username of it
a,b=admins(2); dist=[]; bad=[]
for r in range(20):
    reset([a,b])
    res=par([lambda:patch(b,{"status":"LOCKED"},tok=admin(a)),lambda:patch(a,{"email":"mx.%s@qa40.test"%secrets.token_hex(3)},tok=admin(str(uuid.uuid4()))),lambda:patch(b,{"status":"DISABLED","username":uname("mx")},tok=admin(str(uuid.uuid4())))])
    ss=[sig(x) for x in res]; aa=active_admins()
    if any(x[0]==500 for x in ss) or aa<1: bad.append((r,ss,aa))
rec("UU-38e mixed email/username/lock on 2 ADMIN x20",not bad,"bad=%s"%bad[:3])
print("tokens/state sanity: active ADMIN=",active_admins())
print("\n%d PASS / %d FAIL"%(sum(1 for r in RES if r[1]),sum(1 for r in RES if not r[1])))
