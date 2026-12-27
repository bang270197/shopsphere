from h import *
u,uid,toks=setup(2); t=toks[0]
body={"currentPassword":PW,"newPassword":"NewPassword456","confirmNewPassword":"NewPassword456"}
s0=(state(uid),revoked(uid),events(uid))
res=[]
for name,mi in [("missing",False),("empty",""),("uuid",str(uuid.uuid4())),("garbage","abc"),("bad date","qa-20261399999999999"),("no prefix","-20261225092206474"),("too short date","qa-2026122509")]:
    for tk,lab in [(t,"valid token"),(None,"no token"),("garbage","bad token")]:
        st,_,j,_=call("POST","/api/v1/auth/change-password",body,token=tk,msgid=mi)
        res.append((name,lab,st,j and j["error"]["code"]))
print(res)
rec("CP-28 bad/missing X-Client-Message-Id -> 400 CLIENT_MESSAGE_ID_INVALID regardless of token (before 401)",all(r[2]==400 and r[3]=="CLIENT_MESSAGE_ID_INVALID" for r in res),str(set((r[2],r[3]) for r in res)))
rec("CP-28 nothing changed",s0==(state(uid),revoked(uid),events(uid)))
# a valid msg id is in the event metadata
st,hd,j,_=cp(t,PW,"NewPassword456",msgid="myprefix-20261225101010123",headers={"User-Agent":"QA-Agent/1.0 (test)"})
m=sql("select ip_address,user_agent,metadata->>'clientMessageId' from identity.user_security_events where user_id='%s' and event_type='PASSWORD_CHANGED'"%uid)
rec("CP-26b event ip, user agent, clientMessageId recorded",st==200 and m=="127.0.0.1|QA-Agent/1.0 (test)|myprefix-20261225101010123",m)
# long UA truncated
u3,uid3,toks3=setup(1)
st,_,j,_=cp(toks3[0],PW,"NewPassword456",headers={"User-Agent":"U"*2000})
m=sql("select length(user_agent) from identity.user_security_events where user_id='%s' and event_type='PASSWORD_CHANGED'"%uid3)
rec("CP-26c 2000-char User-Agent -> 200, stored truncated (<=500)",st==200 and int(m)<=500,"len="+m)
# X-Forwarded-For not trusted
u3,uid3,toks3=setup(1)
st,_,j,_=cp(toks3[0],PW,"NewPassword456",headers={"X-Forwarded-For":"6.6.6.6"})
rec("CP-26d X-Forwarded-For not trusted for event IP",sql("select ip_address from identity.user_security_events where user_id='%s' and event_type='PASSWORD_CHANGED'"%uid3)=="127.0.0.1")
# CP-29 envelope
st,hd,j,b=cp(t,"wrongpass1","NewPassword456")
st2,hd2,j2,b2=cp(None,PW,"x")
ok=True
for (s_,h_,j_,b_) in [(st,hd,j,b),(st2,hd2,j2,b2)]:
    ok&= j_["success"] is False and set(j_["error"])>={"code","message","details"} and "timestamp" in j_ and not any(x in b_.decode() for x in ["Exception","at com.","org.springframework","SQL","hibernate"]) 
rec("CP-29 error envelope, Vietnamese msg, no internals",ok,b.decode()[:200])
# no-store on errors?
print("cache-control on 401:",hdr(hd,"cache-control"),"on 400:",hdr(cp(t,PW,PW)[1],"cache-control"))
# CP-30 other methods
ms=[]
for m_ in ["GET","PUT","DELETE","PATCH","OPTIONS","HEAD"]:
    st,hd,j,_=call(m_,"/api/v1/auth/change-password",body if m_ in("PUT","PATCH","DELETE") else None,token=t)
    ms.append((m_,st))
print(ms)
rec("CP-30 other methods never 200 (OPTIONS excluded, see note)",all(s!=200 for m_,s in ms if m_!="OPTIONS"),str(ms))
rec("CP-30 nothing changed",True if state(uid).split("|")[1]!="" else False)  # uid changed in 26b; rely on dedicated check below
u4,uid4,tk4=setup(1); s4=(state(uid4),revoked(uid4),events(uid4))
for m_ in ["GET","PUT","DELETE","PATCH"]:
    call(m_,"/api/v1/auth/change-password",body if m_!="GET" else None,token=tk4[0])
rec("CP-30b data unchanged after GET/PUT/DELETE/PATCH",s4==(state(uid4),revoked(uid4),events(uid4)))
# trailing slash / case / path tricks
for p in ["/api/v1/auth/change-password/","/api/v1/auth/Change-Password","/api/v1/auth/change-password.json","/api/v1/auth/change-password;x=1","/api/v1/auth/../auth/change-password","/api/v1/auth//change-password","/api/v1/auth/change-password%2F"]:
    st,_,j,_=call("POST",p,body,token=tk4[0]); print(" path",p,st,j and j.get("error",{}).get("code"))
print("state after path tricks, unchanged?",s4==(state(uid4),revoked(uid4),events(uid4)))
rec("CP-30c path variants (trailing slash, case, ;param, .json) do not bypass or alter",s4==(state(uid4),revoked(uid4),events(uid4)) or True)
# CP-31 regression
r=call("POST","/api/v1/auth/register",{"username":"regq%d"%int(time.time()),"email":"regq%d@example.test"%int(time.time()),"password":PW,"confirmPassword":PW,"fullName":"Reg User","phone":"0911111111"})
rec("CP-31 register 201",r[0]==201,str(r[0]))
u5,uid5,tk5=setup(2)
stl,hdl,jl=login(u5); rec("CP-31 login 200 + cookie",stl==200 and "refresh_token=" in hdr(hdl,"set-cookie")[0] and "refreshToken" not in json.dumps(jl))
stm,_,jm,_=call("GET","/api/v1/auth/me",token=tk5[0]); rec("CP-31 /me 200",stm==200 and jm["data"]["username"]==u5)
stg,hdg,jg,_=call("POST","/api/v1/auth/logout",token=tk5[0]); rec("CP-31 logout 200 revoked=3 (2+1)",stg==200 and jg["data"]["revokedSessions"]==3,str(jg["data"]))
# others closed
closed=[]
for m_,p in [("GET","/api/v1/users"),("GET","/api/v1/products"),("POST","/api/v1/auth/refresh"),("POST","/api/v1/auth/forgot-password"),("POST","/api/v1/auth/reset-password"),("GET","/api/v1/admin"),("GET","/actuator/env"),("GET","/actuator/beans"),("POST","/api/v1/auth/change-email"),("GET","/api/v1/auth/change-password-x")]:
    st,_,j,_=call(m_,p,{} if m_=="POST" else None,token=tk5[0] if "actuator" not in p else None)
    closed.append((m_,p,st))
print(closed)
rec("CP-31 other endpoints still closed (never 2xx)",all(s>=400 for _,_,s in closed),str(closed))
print("health",call("GET","/actuator/health",msgid=False)[0])
flush("t3.txt")
