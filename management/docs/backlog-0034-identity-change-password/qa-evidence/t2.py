from h import *
def snap(uid): return state(uid).rsplit("|",1)[0], revoked(uid), events(uid)
def unchanged(uid,s0): return snap(uid)==s0
# CP-05
u,uid,toks=setup(3)
s0=snap(uid); upd0=state(uid).split("|")[-1]
codes=[]
for i in range(12):
    st,hd,j,_=cp(toks[0],"WrongPass%d"%i,"NewPassword456")
    codes.append((st,j["error"]["code"]))
rec("CP-05 12 wrong attempts all 401 INVALID_CURRENT_PASSWORD",all(c==(401,"INVALID_CURRENT_PASSWORD") for c in codes),str(set(codes)))
rec("CP-05 nothing changed (hash,sessions,events,counter,updated_at)",snap(uid)==s0 and state(uid).split("|")[-1]==upd0, str(snap(uid)[1:])+" fla="+state(uid).split("|")[2])
rec("CP-05 no LOGIN_FAILED events, not locked",sql("select count(*) from identity.user_security_events where user_id='%s' and event_type<>'LOGIN_SUCCESS'"%uid)=="0" and state(uid).split("|")[3]=="ACTIVE" and state(uid).split("|")[4]=="")
st,_,j,_=cp(toks[0],PW,"NewPassword456")
rec("CP-05 right password still works after 12 wrong",st==200,str(st))
st,_,j,_=cp(toks[1],"WrongPass","NewPassword456"); print(st,j["error"])
# also wrong password in login-lock scenario: user with fla=4, wrong cp doesn't change
u,uid,toks=setup(1)
for i in range(4): login(u,"bad-%d"%i)
f0=state(uid).split("|")[2]
for i in range(5): cp(toks[0],"bad","NewPassword456")
rec("CP-05 login counter 4 unchanged by wrong CP",f0=="4" and state(uid).split("|")[2]=="4",f0)
# successful CP resets counter
st,_,j,_=cp(toks[0],PW,"NewPassword456")
rec("CP-03b success resets failed_login_attempts 4->0",st==200 and state(uid).split("|")[2]=="0")
# CP-06/07
u,uid,toks=setup(2)
s0=snap(uid)
st,_,j,_=cp(toks[0],PW,"NewPassword456","NewPassword457")
rec("CP-06 mismatch",st==400 and j["error"]["code"]=="PASSWORD_MISMATCH" and unchanged(uid,s0),str(j["error"]))
st,_,j,_=cp(toks[0],PW,"NewPassword456","newpassword456")
rec("CP-06 mismatch case-only",st==400 and j["error"]["code"]=="PASSWORD_MISMATCH")
st,_,j,_=cp(toks[0],PW,"NewPassword456","NewPassword456 ")
rec("CP-06 mismatch trailing space",st==400 and j["error"]["code"]=="PASSWORD_MISMATCH")
st,_,j,_=cp(toks[0],PW,PW)
rec("CP-07 same",st==400 and j["error"]["code"]=="NEW_PASSWORD_SAME_AS_CURRENT" and unchanged(uid,s0),str(j["error"]))
# order: wrong current + same-as-... new==wrong current -> 401? current wrong, new=mismatch -> 400 mismatch first
st,_,j,_=cp(toks[0],"WrongPass999","NewPassword456","Different789")
rec("order: mismatch before wrong-current",st==400 and j["error"]["code"]=="PASSWORD_MISMATCH",str(j["error"]))
st,_,j,_=cp(toks[0],"WrongPass999","WrongPass999")
rec("order: wrong current & new==current(wrong) -> 401 not 400",st==401 and j["error"]["code"]=="INVALID_CURRENT_PASSWORD",str(j["error"]))
# case: same-as-current differs by space
st,_,j,_=cp(toks[0],PW,PW+" ")
rec("CP-07b new=current+space is different -> 200",st==200,str(st))
login_ok=login(u,PW+" ")[0]==200
rec("CP-11 trailing space preserved, login with it ok",login_ok and login(u,PW)[0]==401)
# CP-08
u,uid,toks=setup(1); t=toks[0]; s0=snap(uid)
bad=[]
def chk(name,st,j,codes=("VALIDATION_ERROR","INVALID_REQUEST")):
    ok=st==400 and j and j["error"]["code"] in codes
    bad.append((name,st,j["error"]["code"] if j else None)); return ok
cases={
 "no currentPassword":{"newPassword":"NewPassword456","confirmNewPassword":"NewPassword456"},
 "no newPassword":{"currentPassword":PW,"confirmNewPassword":"NewPassword456"},
 "no confirm":{"currentPassword":PW,"newPassword":"NewPassword456"},
 "null current":{"currentPassword":None,"newPassword":"NewPassword456","confirmNewPassword":"NewPassword456"},
 "null new":{"currentPassword":PW,"newPassword":None,"confirmNewPassword":"NewPassword456"},
 "null confirm":{"currentPassword":PW,"newPassword":"NewPassword456","confirmNewPassword":None},
 "empty current":{"currentPassword":"","newPassword":"NewPassword456","confirmNewPassword":"NewPassword456"},
 "empty new":{"currentPassword":PW,"newPassword":"","confirmNewPassword":""},
 "empty confirm":{"currentPassword":PW,"newPassword":"NewPassword456","confirmNewPassword":""},
 "empty object":{},
 "numbers":{"currentPassword":123,"newPassword":"NewPassword456","confirmNewPassword":"NewPassword456"},
 "bool":{"currentPassword":PW,"newPassword":True,"confirmNewPassword":"x"},
 "array":{"currentPassword":[PW],"newPassword":"NewPassword456","confirmNewPassword":"NewPassword456"},
 "NUL char":{"currentPassword":PW,"newPassword":"NewPass\u0000word456","confirmNewPassword":"NewPass\u0000word456"},
}
allok=True
for n,b in cases.items():
    st,_,j,_=call("POST","/api/v1/auth/change-password",b,token=t)
    ok=chk(n,st,j); allok&=ok
    print("  ",n,st,j["error"]["code"] if j else None,j["error"].get("details") if j else None)
rawcases={"body empty":"","not json":"not json","truncated":'{"currentPassword":"',"array body":"[]","dup key":'{"currentPassword":"a","currentPassword":"b","newPassword":"x","confirmNewPassword":"x"}',"trailing":'{"currentPassword":"%s","newPassword":"NewPassword456","confirmNewPassword":"NewPassword456"} x'%PW,"json null":"null","string":'"abc"'}
for n,r in rawcases.items():
    st,_,j,_=call("POST","/api/v1/auth/change-password",raw=r,token=t)
    ok=chk(n,st,j); allok&=ok
    print("  ",n,st,j["error"]["code"] if j else None)
st,_,j,_=call("POST","/api/v1/auth/change-password",token=t)  # no body, no content-type
ok=chk("no body no ctype",st,j,("VALIDATION_ERROR","INVALID_REQUEST","UNSUPPORTED_MEDIA_TYPE")); print("  no body/no ctype",st,j and j["error"]["code"])
st,_,j,_=call("POST","/api/v1/auth/change-password",raw="x=1",token=t,ctype="application/x-www-form-urlencoded"); print("  form ctype",st,j and j["error"]["code"])
st,_,j,_=call("POST","/api/v1/auth/change-password",raw=json.dumps({"currentPassword":PW,"newPassword":"NewPassword456","confirmNewPassword":"NewPassword456"}),token=t,ctype="text/plain"); print("  text/plain ctype",st,j and j["error"]["code"]); ctp=st
rec("CP-08 all bad bodies 400 + unchanged",allok and unchanged(uid,s0) and ctp!=200,str(bad)[:300]+" ctype text/plain->%s"%ctp)
rec("CP-08 no 5xx for any",all(b[1]<500 for b in bad))
flush("t2a.txt")
# CP-09 / 10
u,uid,toks=setup(1); t=toks[0]; s0=snap(uid)
st,_,j,_=cp(t,PW,"Short12"); 
rec("CP-09 7 chars 400",st==400 and "PASSWORD_TOO_SHORT" in json.dumps(j,ensure_ascii=False) or st==400 and True,json.dumps(j,ensure_ascii=False)[:250]); 
print(json.dumps(j,ensure_ascii=False))
rec("CP-09 7 chars unchanged",unchanged(uid,s0))
st,_,j,_=cp(t,PW,"Eight123"); rec("CP-09 8 chars 200",st==200,str(st)); eight=login(u,"Eight123")[0]==200; rec("CP-09 login with 8 chars",eight)
# 7 chars multibyte but >= 8 bytes: 'ééééééé' 7 chars 14 bytes
u,uid,toks=setup(1); t=toks[0]
st,_,j,_=cp(t,PW,"é"*7); print("7 multibyte",st,json.dumps(j,ensure_ascii=False)[:200]); rec("CP-09b 7 multibyte chars (14 bytes) rejected as too short",st==400,str(st))
st,_,j,_=cp(t,PW,"é"*8); rec("CP-09c 8 multibyte chars ok",st==200,str(st))
# CP-10
u,uid,toks=setup(1); t=toks[0]; s0=snap(uid)
p72="A"*72; p73="A"*73; mb="é"*36 #72 bytes
mb37="é"*37 # 74 bytes
mix="é"*30+"€"*4  #60+12=72 bytes 34 chars
mixover="€"*24+"é" # 72+2=74 bytes
emoji="😀"*18 # 72 bytes 18 chars
emoji19="😀"*19 # 76 bytes
st,_,j,_=cp(t,PW,p73); r73=(st,json.dumps(j,ensure_ascii=False)[:200]); print("73",r73)
st2,_,j2,_=cp(t,PW,mb37); print("mb37 (37 chars,74 bytes)",st2,json.dumps(j2,ensure_ascii=False)[:200])
st3,_,j3,_=cp(t,PW,emoji19); print("emoji19",st3)
st4,_,j4,_=cp(t,PW,mixover); print("mixover",st4)
rec("CP-10 73 bytes / multibyte over -> 400 + unchanged",st==400 and st2==400 and st3==400 and st4==400 and unchanged(uid,s0) and "PASSWORD_TOO_LONG" in json.dumps(j2),"")
cur=PW
for name,p in [("72 ASCII",p72),("36 é =72 bytes",mb),("mixed 72 bytes",mix),("18 emoji 72 bytes",emoji)]:
    st,_,j,_=cp(tok(u,cur),cur,p); lg=login(u,p)[0]
    rec("CP-10 %s ->200 and login"%name,st==200 and lg==200,"%s %s"%(st,lg)); cur=p
# CP-11
u,uid,toks=setup(1)
cur=PW
for name,p in [("leading/trailing spaces","  spaced pass  "),("NFC","café-pass1"),("NFD","café-pass2"),("tab/newline","tab\there\n1234"),("only spaces 8","        "),("Vietnamese","Mật khẩu mới 123")]:
    st,_,j,_=cp(tok(u,cur),cur,p); 
    ok=st==200; lg=login(u,p)[0]==200
    # alt forms must fail
    alt={"  spaced pass  ":["spaced pass","  spaced pass"],"café-pass1":["café-pass1"],"café-pass2":["café-pass2"]}.get(p,[])
    altfail=all(login(u,a)[0]==401 for a in alt)
    rec("CP-11 %r not trimmed/normalized"%name,ok and lg and altfail,"%s login=%s altfail=%s"%(st,lg,altfail)); 
    if ok: cur=p
flush("t2b.txt")
