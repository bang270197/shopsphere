from h import *
import re
# CP-01..04
u,uid,toks=setup(3)
old=state(uid).split("|")[0]
print("before",state(uid),revoked(uid))
st,hd,j,_=cp(toks[0],PW,"NewPassword456")
print(st,j,hdr(hd,"set-cookie"),hdr(hd,"cache-control"))
ck=hdr(hd,"set-cookie")[0]
rec("CP-01 status/body",st==200 and j["data"]["revokedSessions"]==3 and set(j["data"])=={"message","passwordChangedAt","revokedSessions"} and "token" not in json.dumps(j).lower().replace("passwordchangedat",""),str(j["data"]))
rec("CP-01 no-store",hdr(hd,"cache-control")==["no-store"],str(hdr(hd,"cache-control")))
rec("CP-01 cookie",ck.startswith("refresh_token=;") and "Max-Age=0" in ck and "Path=/api/v1/auth" in ck and "HttpOnly" in ck and "SameSite=Lax" in ck and "Secure" not in ck, ck)
nh,pca,fla,stt,lu,upd=state(uid).split("|")
db_pca=sql("select to_char(password_changed_at at time zone 'UTC','YYYY-MM-DD\"T\"HH24:MI:SS.MS\"Z\"') from identity.users where id='%s'"%uid)
rec("CP-01 passwordChangedAt matches DB",j["data"]["passwordChangedAt"]==db_pca,j["data"]["passwordChangedAt"]+" vs "+db_pca)
rec("CP-02 old pw",login(u,PW)[0]==401 and login(u,PW)[2]["error"]["code"]=="INVALID_CREDENTIALS")
rec("CP-02 new pw",login(u,"NewPassword456")[0]==200)
rec("CP-03 hash BCrypt new",re.match(r"^\$2[aby]\$10\$.{53}$",nh) is not None and nh!=old and len(nh)==60,nh[:7]+" len%d"%len(nh))
rec("CP-03 pca/fla",pca!="" and fla=="0",pca+" "+fla)
# after the new login there is 1 new token; check the 3 old
rt=sql("select count(*) filter(where revoked_at is not null) from identity.refresh_tokens where user_id='%s'"%uid)
rec("CP-03 3 tokens revoked (+1 new from CP-02 login unrevoked)",rt=="3",revoked(uid))
print("Updated_at",upd)
# CP-26 event
ev=sql("select result,user_id=actor_user_id and user_id='%s',ip_address,user_agent,metadata::text,description from identity.user_security_events where user_id='%s' and event_type='PASSWORD_CHANGED'"%(uid,uid))
print(ev)
rec("CP-26 one event SUCCESS",events(uid)=="1" and ev.startswith("SUCCESS|t|"),ev)
rec("CP-26 metadata",'"revokedSessions": 3' in ev and "clientMessageId" in ev and "NewPassword456" not in ev and PW not in ev and "$2" not in ev,ev)
# CP-04 no active session
u2,uid2=newuser()
t=jwt(uid2)
st,hd,j,_=cp(t,PW,"Another789pw")
rec("CP-04 revoked=0 200",st==200 and j["data"]["revokedSessions"]==0 and events(uid2)=="1",str(j))
rec("CP-04 login new ok",login(u2,"Another789pw")[0]==200)
# CP-32: access token still usable after change
st,_,j,_=call("GET","/api/v1/auth/me",token=toks[1])
rec("CP-32 old access token /me 200 after change",st==200,str(st))
st,_,j2,_=cp(toks[1],"NewPassword456","Third123456")  # second change with old access token works
rec("CP-32b old access token can still change pw (documented limitation)",st==200,str(j2))
flush("t1.txt")
