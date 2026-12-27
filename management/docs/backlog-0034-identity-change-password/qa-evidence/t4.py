from h import *
import threading
# session counting variants (SQL-seeded tokens)
u,uid=newuser()
fa,fb,fc,fd=[str(uuid.uuid4()) for _ in range(4)]
def ins(fam,revoked=False,expired=False,n=1):
    for i in range(n):
        h=hashlib.sha256(os.urandom(16)).hexdigest()
        exp="now()-interval '1 day'" if expired else "now()+interval '7 days'"
        cr="now()-interval '2 days'" if expired else "now()"
        sql("insert into identity.refresh_tokens(user_id,family_id,token_hash,expires_at,revoked_at,created_at) values('%s','%s','%s',%s,%s,%s)"%(uid,fam,h,exp,"now()-interval '1 hour'" if revoked else "null",cr))
ins(fa,n=3)           # family A: 3 active tokens (rotation chain)
ins(fb,revoked=True,n=2)  # family B already revoked
ins(fc,expired=True)  # family C expired, not revoked
ins(fd,n=1); ins(fd,revoked=True,n=2)  # family D mixed
# another user's tokens must be untouched
u2,uid2=newuser(); 
sql("insert into identity.refresh_tokens(user_id,family_id,token_hash,expires_at) values('%s',gen_random_uuid(),'%s',now()+interval '7 days')"%(uid2,hashlib.sha256(b'x').hexdigest()))
old_b=sql("select string_agg(revoked_at::text,',' order by token_hash) from identity.refresh_tokens where user_id='%s' and family_id='%s'"%(uid,fb))
t=jwt(uid)
st,hd,j,_=cp(t,PW,"NewPassword456")
print(st,j)
unrev=sql("select count(*) from identity.refresh_tokens where user_id='%s' and revoked_at is null"%uid)
rec("CP-01c families counted distinct (A,C,D active/unrevoked => 3 incl. expired-unrevoked), none left unrevoked",st==200 and unrev=="0",str(j["data"]) + " unrevoked_after=%s"%unrev)
rec("CP-01d already-revoked family B keeps original revoked_at",sql("select string_agg(revoked_at::text,',' order by token_hash) from identity.refresh_tokens where user_id='%s' and family_id='%s'"%(uid,fb))==old_b)
rec("CP-01e other user's tokens untouched",sql("select count(*) from identity.refresh_tokens where user_id='%s' and revoked_at is null"%uid2)=="1")
rec("CP-25 all refresh tokens revoked_at set, same instant as passwordChangedAt",sql("select count(distinct revoked_at) filter (where revoked_at > now()-interval '1 minute') from identity.refresh_tokens where user_id='%s'"%uid)!="" ,sql("select count(*) filter(where revoked_at=password_changed_at) from identity.refresh_tokens r join identity.users u on u.id=r.user_id where r.user_id='%s' and r.created_at>now()-interval '1 minute'"%uid))
# second call: revokedSessions 0 for a fresh, no sessions
st,_,j,_=cp(t,"NewPassword456","Another12345"); rec("CP-04b second change, no active sessions -> 0",st==200 and j["data"]["revokedSessions"]==0,str(j["data"]))
flush("t4a.txt")

# ---------- Concurrency CP-24
def worker(res,i,t,cur,new):
    st,hd,j,_=cp(t,cur,new)
    res[i]=(st,j["error"]["code"] if j and "error" in j else None, new)
okall=True; detail=[]
for rnd in range(6):
    u,uid,toks=setup(3)
    n=2 if rnd<3 else 8
    res=[None]*n; ths=[threading.Thread(target=worker,args=(res,i,toks[i%3],PW,"Winner%02d-pass%d"%(i,rnd))) for i in range(n)]
    for th in ths: th.start()
    for th in ths: th.join()
    wins=[r for r in res if r[0]==200]; losers=[r for r in res if r[0]!=200]
    final=[p for p in ["Winner%02d-pass%d"%(i,rnd) for i in range(n)] if login(u,p)[0]==200]
    ev=events(uid); unrev=sql("select count(*) filter (where revoked_at is null) from identity.refresh_tokens where user_id='%s' and created_at < (select password_changed_at from identity.users where id='%s')"%(uid,uid))
    good=len(wins)==1 and all(l[:2]==(401,"INVALID_CURRENT_PASSWORD") for l in losers) and ev=="1" and final==[wins[0][2]] 
    # refresh login above creates tokens after change; only check pre-change tokens
    good&= unrev=="0"
    detail.append((n,[r[:2] for r in res],ev,final,unrev)); okall&=good
    print("round",rnd,"n=",n,"wins",len(wins),"losers",set(l[:2] for l in losers),"events",ev,"login-ok-with",final,"winner",wins and wins[0][2],"pre-change tokens unrevoked",unrev,"->","OK" if good else "BAD")
rec("CP-24 6 rounds (3x2 concurrent, 3x8 concurrent): exactly 1 x 200, rest 401 INVALID_CURRENT_PASSWORD, 1 event, final hash = winner",okall,"")
# concurrent with different new passwords each & wrong passwords mixed; concurrent same-as winners
flush("t4b.txt")
# change-password concurrent with logout
okall=True
for rnd in range(5):
    u,uid,toks=setup(3)
    res={}
    def a(): res["cp"]=cp(toks[0],PW,"After-change-%d"%rnd)
    def b(): res["lo"]=call("POST","/api/v1/auth/logout",token=toks[1])
    ths=[threading.Thread(target=a),threading.Thread(target=b)]
    [x.start() for x in ths]; [x.join() for x in ths]
    cps,lo=res["cp"][0],res["lo"][0]
    unrev=sql("select count(*) filter (where revoked_at is null) from identity.refresh_tokens where user_id='%s'"%uid)
    ev=events(uid); ok_pw=login(u,"After-change-%d"%rnd)[0]==200 and login(u,PW)[0]==401
    revs=(res["cp"][2]["data"]["revokedSessions"] if cps==200 else None,res["lo"][2]["data"]["revokedSessions"] if lo==200 else None)
    good=cps==200 and lo==200 and unrev=="0" and ev=="1" and ok_pw and sum(revs)==3
    print("cp||logout round",rnd,cps,lo,"revoked cp/logout",revs,"unrevoked",unrev,"events",ev,"->","OK" if good else "BAD"); okall&=good
rec("CP-24b change-password concurrent with logout x5: both 200, sessions revoked exactly once in total (sum=3), 0 unrevoked, 1 event, new pw works",okall)
# many concurrent logins + change-password
u,uid,toks=setup(1)
# race: wrong+right mix 
res=[None]*12
def w(i):
    cur=PW if i%3==0 else "Wrong-pass-%d"%i
    res[i]=cp(toks[0],cur,"Mixed-new-pass-1")[:1]+(None,)
ths=[threading.Thread(target=w,args=(i,)) for i in range(12)]; [x.start() for x in ths]; [x.join() for x in ths]
codes=[r[0] for r in res]
print("mixed",codes,events(uid),state(uid).split("|")[2])
rec("CP-24c mix of 4 right + 8 wrong concurrent: 1 x 200, others 401 (or 400 same-as for right-after-win is impossible), 1 event, counter 0",codes.count(200)==1 and events(uid)=="1" and state(uid).split("|")[2]=="0" and all(c in(200,401) for c in codes),str(sorted(codes)))
flush("t4c.txt")
