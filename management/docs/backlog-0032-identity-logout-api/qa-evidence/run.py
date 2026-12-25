import sys; sys.path.insert(0,'/private/tmp/claude-502/-Users-nguyenngocbang-Main-vibecode-shopsphere-management/356de89d-1673-40c1-b4e3-ef64a3f32882/scratchpad')
from lib import *
import threading, re
R=[]
def chk(id, ok, note=""):
    R.append((id,"PASS" if ok else "FAIL",note)); print(id,"PASS" if ok else "FAIL",note)
def LO(a,**kw):
    h={"Authorization":"Bearer "+a}; h.update(kw.pop("h",{})); return req("POST","/api/v1/auth/logout",headers=h,**kw)
def code(j): return (j or {}).get("error",{}).get("code")
def newuser(n):
    u="qa"+n+uuid.uuid4().hex[:6]; assert register(u)[0]==201; return u
def mk(n,sessions):
    u=newuser(n); toks=[]
    for _ in range(sessions): toks.append(tok(u))
    return u,toks
def revoked(u): return psql("select count(*) filter (where revoked_at is not null), count(*) from identity.refresh_tokens where user_id='%s'"%uid(u))
def events(u): return psql("select count(*) from identity.user_security_events where event_type='LOGOUT' and user_id='%s'"%uid(u))
now=int(time.time())
def claims(u,**kw):
    c={"sub":uid(u),"aud":"shopsphere-api","iss":"shopsphere","roles":["CUSTOMER"],"perms":["product:read"],"iat":now,"exp":now+900,"jti":str(uuid.uuid4())}
    for k,v in kw.items():
        if v is None: c.pop(k,None)
        else: c[k]=v
    return c

# TC-01
u,t=mk("a",3); print(revoked(u))
c,h,j,txt=LO(t[0][0],h={"Cookie":t[0][1].split(";")[0]})
chk("TC-01",c==200 and j["data"]["revokedSessions"]==3 and revoked(u)=="3|3",f"{c} {j['data']} db={revoked(u)}")
sc=h.get_all("Set-Cookie"); print(sc, h.get("Cache-Control"))
# TC-18
s=sc[0] if sc else ""
chk("TC-18",len(sc)==1 and s.startswith("refresh_token=;") and "Path=/api/v1/auth" in s and "Max-Age=0" in s and "HttpOnly" in s and "SameSite=Lax" in s and "Secure" not in s and "Domain" not in s and h.get("Cache-Control")=="no-store" and not re.search(r"eyJ|[A-Za-z0-9_-]{43}",txt),f"Set-Cookie={s}; CC={h.get('Cache-Control')}; body={txt}")
# TC-04
r=[LO(t[1][0])[2]["data"]["revokedSessions"] for _ in range(2)]
chk("TC-04",r==[0,0] and events(u)=="3",f"second/third={r}; LOGOUT events={events(u)}")
# TC-02
u2,t2=mk("b",1); c,h,j,_=LO(t2[0][0]); chk("TC-02",c==200 and j["data"]["revokedSessions"]==1 and revoked(u2)=="1|1",f"{c} {j['data']}")
# TC-03
u3,t3=mk("c",0); a,_=None,None
a=jwt(claims(u3)); c,h,j,_=LO(a); chk("TC-03a-nosession",c==200 and j["data"]["revokedSessions"]==0 and events(u3)=="1",f"{c} {j['data']} events={events(u3)}")
u3b,t3b=mk("c2",2); psql("update identity.refresh_tokens set expires_at=now()-interval '1 hour' where user_id='%s' and family_id=(select family_id from identity.refresh_tokens where user_id='%s' limit 1)"%(uid(u3b),uid(u3b)))
fam=psql("select count(distinct family_id) from identity.refresh_tokens where user_id='%s' and expires_at>now()"%uid(u3b))
c,h,j,_=LO(t3b[0][0]); chk("TC-03b-expired-token-not-counted",c==200 and j["data"]["revokedSessions"]==int(fam) and int(fam)==1,f"{c} {j['data']} live families={fam}; revoked={revoked(u3b)}")
# TC-05
ua,ta=mk("d1",2); ub,tb=mk("d2",2)
c1=LO(ta[0][0])[0:1]; 
r=LO(tb[0][0],h={"Cookie":"refresh_token=garbage"})
# cookie of other user
ua2,ta2=mk("d3",1)
r2=LO(ta2[0][0],h={"Cookie":tb[1][1].split(";")[0]})
chk("TC-05",c1[0]==200 and r[0]==200 and r[2]["data"]["revokedSessions"]==2 and r2[0]==200 and r2[2]["data"]["revokedSessions"]==1 and revoked(ub)=="2|2",f"nocookie=200, junk={r[0]} {r[2]['data']}, otheruser cookie={r2[0]}; (ub already logged out by junk test) ")
# stronger: other user's cookie must not revoke other user's tokens
uc,tc=mk("d4",2); ud,td=mk("d5",1)
r=LO(td[0][0],h={"Cookie":tc[0][1].split(";")[0]})
chk("TC-05b-foreign-cookie-untouched",r[0]==200 and revoked(uc)=="0|2" and revoked(ud)=="1|1",f"{r[0]} uc={revoked(uc)} ud={revoked(ud)}")
# TC-06
bad=[("none",{}),("basic",{"Authorization":"Basic dXNlcjpwYXNz"}),("empty bearer",{"Authorization":"Bearer "}),("bearer-only",{"Authorization":"Bearer"}),("lowercase scheme",{"Authorization":"bearer x"})]
out=[]
for n,hh in bad:
    c,h,j,_=req("POST","/api/v1/auth/logout",headers=hh); out.append((n,c,code(j)))
print(out)
chk("TC-06",all(c==401 and k=="MISSING_ACCESS_TOKEN" for n,c,k in out if n in("none","basic","empty bearer","bearer-only")),str(out))
# TC-07
ue,te=mk("e",1)
c,h,j,_=LO(jwt(claims(ue,iat=now-2000,exp=now-1000)));chk("TC-07",c==401 and code(j)=="ACCESS_TOKEN_EXPIRED" and revoked(ue)=="0|1",f"{c} {code(j)}")
# TC-08
good=jwt(claims(ue)); p=good.split(".")
tamp=p[0]+"."+b64(json.dumps(dict(json.loads(base64.urlsafe_b64decode(p[1]+"==")),sub=str(uuid.uuid4()))).encode())+"."+p[2]
cases={"wrong-secret":jwt(claims(ue),secret=b"another-secret-0123456789abcdef0123456789"),"tampered-payload":tamp,"alg-none":jwt(claims(ue),alg="none"),"garbage":"abc.def.ghi","garbage2":"notatoken","empty-sig":p[0]+"."+p[1]+".","two-parts":p[0]+"."+p[1],"alg-HS512":None}
# HS512 with correct secret
hs=b64(json.dumps({"alg":"HS512","typ":"JWT"}).encode())+"."+p[1]; cases["alg-HS512"]=hs+"."+b64(hmac.new(SECRET,hs.encode(),hashlib.sha512).digest())
out={}
for n,tk in cases.items():
    c,h,j,_=LO(tk); out[n]=(c,code(j))
print(out)
chk("TC-08",all(v==(401,"INVALID_ACCESS_TOKEN") for k,v in out.items() if k!="garbage2") and out["garbage2"][0]==401,str(out))
# TC-09
cs={"wrong-iss":claims(ue,iss="evil"),"wrong-aud":claims(ue,aud="other"),"no-sub":claims(ue,sub=None),"no-exp":claims(ue,exp=None),"sub-not-uuid":claims(ue,sub="not-a-uuid"),"no-iss":claims(ue,iss=None),"no-aud":claims(ue,aud=None),"aud-array-ok?":claims(ue,aud=["shopsphere-api"]),"nbf-future":claims(ue,nbf=now+3600)}
out={}
for n,cl in cs.items():
    c,h,j,_=LO(jwt(cl)); out[n]=(c,code(j))
print(out)
chk("TC-09",all(out[k]==(401,"INVALID_ACCESS_TOKEN") for k in["wrong-iss","wrong-aud","no-sub","no-exp","sub-not-uuid","no-iss","no-aud"]),str(out))
chk("QA-nbf-future",out["nbf-future"][0]==401,str(out["nbf-future"]))
# TC-10
rt=t[0][1].split(";")[0].split("=")[1]
out={}
out["refresh-opaque"]=LO(rt)[0::2]
out["jwt-no-roles-perms"]=LO(jwt(claims(ue,roles=None,perms=None)))[0::2]
out["jwt-no-roles"]=LO(jwt(claims(ue,roles=None)))[0::2]
res={k:(v[0],code(v[1])) for k,v in out.items()}
print(res)
chk("TC-10",res["refresh-opaque"]==(401,"UNSUPPORTED_TOKEN_TYPE") and res["jwt-no-roles-perms"]==(401,"UNSUPPORTED_TOKEN_TYPE"),str(res))
# TC-11 disabled/locked, TC-12 soft-deleted, TC-13 no roles
for st,tc_ in(("DISABLED","TC-11a"),("LOCKED","TC-11b")):
    uu,tt=mk("f",2); psql("update identity.users set status='%s' where id='%s'"%(st,uid(uu))); c,h,j,_=LO(tt[0][0])
    chk(tc_,c==200 and j["data"]["revokedSessions"]==2 and revoked(uu)=="2|2",f"{st}: {c} {j and j['data']}")
print(psql("select column_name from information_schema.columns where table_schema='identity' and table_name='users'").replace("\n",","))
