import sys; sys.path.insert(0,"/private/tmp/claude-502/-Users-nguyenngocbang-Main-vibecode-shopsphere-management/4c681eef-59d7-4a13-8a9c-76e34272312d/scratchpad")
from ud import *
C1=uid("customer01"); LK=uid("customer02"); MU=uid("multi01"); NR=uid("norole01"); DEL=uid("customer99"); GH=uid("ghost01"); RV=uid("revoked01"); ST=uid("staff01")
# UD-01
s,h,j,t=call(P+C1); d=j["data"]
keys={"id","username","email","status","roles","createdAt","updatedAt","lastLoginAt","passwordChangedAt"}
rec("UD-01",s==200 and set(d)==keys and nostore(h) and j["success"] is True and "timestamp" in j,"200 keys=%s cache-control=%r body=%s"%(sorted(d),h.get("cache-control"),t))
rec("UD-21",d["createdAt"]=="2026-12-03T00:00:00Z" and d["updatedAt"]=="2026-12-20T10:11:12Z" and d["lastLoginAt"]=="2026-12-22T04:05:06Z" and d["passwordChangedAt"]=="2026-12-21T01:02:03Z","ISO UTC Z: "+json.dumps(d))
s,h,j,t=call(P+LK); rec("UD-02",s==200 and j["data"]["status"]=="LOCKED" and nostore(h),"%s %s"%(s,j["data"]["status"]))
s,h,j,t=call(P+MU); rec("UD-03",s==200 and j["data"]["status"]=="DISABLED","%s %s roles=%s"%(s,j["data"]["status"],j["data"]["roles"])); roles_mu=j["data"]["roles"]
s,h,j,t=call(P+C1,hdr=True,tok=None); rec("UD-04",s==401 and err(j)=="MISSING_ACCESS_TOKEN" and nostore(h),"%s %s"%(s,err(j)))
for a in ["Basic abc","Token x"]:
    s,h,j,t=call(P+C1,tok=None,auth=a); print("  note auth=%r -> %s %s"%(a,s,err(j)))
s,h,j,t=call(P+C1,tok="garbage.not.jwt"); r1=(s,err(j))
bad=jwt(["user:read"],["ADMIN"],secret=b"wrong-secret-wrong-secret-wrong-secret-xx"); s2,h2,j2,_=call(P+C1,tok=bad)
rec("UD-05",r1==(401,"INVALID_ACCESS_TOKEN") and (s2,err(j2))==(401,"INVALID_ACCESS_TOKEN") and nostore(h),"garbage %s, wrong-sig %s,%s"%(r1,s2,err(j2)))
s,h,j,t=call(P+C1,tok=EXPIRED); rec("UD-06",s==401 and err(j)=="ACCESS_TOKEN_EXPIRED" and nostore(h),"%s %s"%(s,err(j)))
# UD-07: how does the verifier detect type? inspect later
s,h,j,t=call(P+C1,tok=REFRESHY); print("  refresh-shaped(typ claims) ->",s,err(j))
RT=sql("select 1")  # placeholder
print("  (superseded by run2 UD-07)",s==401 and err(j)=="UNSUPPORTED_TOKEN_TYPE","refresh-shaped token %s %s"%(s,err(j)))
s,h,j,t=call(P+C1,tok=CUST); rec("UD-08",s==403 and err(j)=="FORBIDDEN" and nostore(h) and "customer01" not in t and C1 not in t,"%s %s body=%s"%(s,err(j),t))
for perms in [[],["USER:READ"],["user:update"],["user:read "]]:
    s,h,j,t=call(P+C1,tok=jwt(perms,["ADMIN"])); print("  perms=%s -> %s %s"%(perms,s,err(j)))
for x in ["abc","123","550e8400-e29b-41d4-a716-44665544000","550e8400e29b41d4a716446655440000"]:
    s,h,j,t=call(P+x); rec("UD-09:"+x,s==400 and err(j)=="INVALID_UUID" and nostore(h) and x not in j["error"]["message"],"%s %s msg=%r"%(s,err(j),j["error"]["message"]))
ZERO="00000000-0000-0000-0000-000000000000"; RND=str(uuid.uuid4())
for x in [RND,ZERO]:
    s,h,j,t=call(P+x); rec("UD-10:"+x,s==404 and err(j)=="USER_NOT_FOUND" and nostore(h) and x not in t,"%s %s %s"%(s,err(j),t))
s,h,j,t=call(P+DEL); s2,h2,j2,t2=call(P+RND)
rec("UD-11",s==404 and err(j)=="USER_NOT_FOUND" and (j["error"]["message"]==j2["error"]["message"]),"deleted vs random: %s/%s same message=%s"%(s,s2,j["error"]["message"]==j2["error"]["message"]))
rec("UD-12",roles_mu==["CUSTOMER","STAFF"],str(roles_mu))
s,h,j,t=call(P+NR); rec("UD-13",s==200 and j["data"]["roles"]==[],"roles=%s"%j["data"]["roles"])
rec("UD-14",s==200 and "lastLoginAt" in j["data"] and j["data"]["lastLoginAt"] is None,"lastLoginAt=%r key present"%j["data"].get("lastLoginAt","ABSENT"))
rec("UD-15",j["data"]["passwordChangedAt"] is None and "passwordChangedAt" in j["data"],"passwordChangedAt=%r"%j["data"].get("passwordChangedAt","ABSENT"))
# UD-16
low=[]
for u in [C1,LK,MU,NR,ST]:
    s,h,j,t=call(P+u); tl=t.lower()
    for w in ["password","hash","failed","locked","deleted","version","token","session","fakehash","$2a"]:
        if w in tl: low.append((u,w))
print("  (superseded by run2 UD-16, key whitelist)","scan 5 bodies for sensitive words: hits=%s"%low)
# UD-17
cases=[("200",P+C1,ADMIN),("400",P+"abc",ADMIN),("401",P+C1,None),("401exp",P+C1,EXPIRED),("403",P+C1,CUST),("404",P+RND,ADMIN)]
out=[]
for nme,p,tk in cases:
    s,h,j,t=call(p,tok=tk); out.append((nme,s,h.get("cache-control"))); 
rec("UD-17",all("no-store" in o[2] for o in out),str(out))
# 22
s,h,j,t=call(P+C1,hdr=False); s2,h2,j2,_=call(P+C1,hdr=False,tok=None); s3,h3,j3,_=call(P+C1,extra={"X-Client-Message-Id":"bad id with space!"})
rec("UD-22",(s,err(j))==(400,"CLIENT_MESSAGE_ID_INVALID") and (s2,err(j2))==(400,"CLIENT_MESSAGE_ID_INVALID") and s3==400,"missing+token %s %s; missing no token %s %s; malformed %s %s; cache-control(400 CMID)=%r"%(s,err(j),s2,err(j2),s3,err(j3),h.get("cache-control")))
# 18/19
s,h,j,t=call(P+"abc",tok=CUST); s2,h2,j2,_=call(P+RND,tok=CUST); s3,h3,j3,_=call(P+C1,tok=CUST)
rec("UD-18",(s,err(j))==(403,"FORBIDDEN") and (s2,err(j2))==(403,"FORBIDDEN") and s3==403 and j["error"]["message"]==j2["error"]["message"]==j3["error"]["message"],"abc %s, random %s, real %s identical messages"%(s,s2,s3))
s,h,j,t=call(P+"abc",tok=None); s2,h2,j2,t2=call(P+"abc",tok=EXPIRED)
rec("UD-19",(s,err(j))==(401,"MISSING_ACCESS_TOKEN") and (s2,err(j2))==(401,"ACCESS_TOKEN_EXPIRED"),"no token %s %s; expired %s %s"%(s,err(j),s2,err(j2)))
# UD-20
s,h,j,t=call(P+GH); a=j["data"]["roles"]; s,h,j,t=call(P+RV); b=j["data"]["roles"]
rec("UD-20",a==["CUSTOMER"] and b==[],"ghost01 (soft-deleted role GHOST + revoked STAFF link)=%s; revoked01 (only revoked STAFF link)=%s"%(a,b))
# 24
U=C1.upper(); s,h,j,t=call(P+U); s0,_,j0,_=call(P+C1)
rec("UD-24:upper",s==200 and j["data"]["id"]==C1,"uppercase -> %s id lowercase=%s"%(s,j["data"]["id"]==C1))
mixed=C1[:8].upper()+C1[8:]; s,h,j,t=call(P+mixed); rec("UD-24:mixed",s==200,str(s))
for lab,x in [("braces","%7B"+C1+"%7D"),("trailing-space",C1+"%20"),("leading-space","%20"+C1),("plus",C1+"+"),("1-1-1-1-1","1-1-1-1-1"),("nonascii-digit",C1[:35]+"%D9%A1"),("fullwidth","%EF%BC%91"+C1[1:]),("urn","urn:uuid:"+C1),("trailing-nl",C1+"%0A"),("trailing-tab",C1+"%09"),("dot",C1+"."),("upper-g",C1[:-1]+"g"),("double-enc-dash",C1.replace("-","%252d")),("percent-dash",C1.replace("-","%2d")),("long",("a"*5000)),("semicolon",C1+";x=1"),("trailing-slash",C1+"/"),("nul","%00"),("nul-suffix",C1+"%00"),("slash-enc","%2F"),("dotdot","..%2F"+C1)]:
    s,h,j,t=call(P+x); print("  UD-24:%-16s -> %s %s ctype=%s cc=%r body[:90]=%r"%(lab,s,err(j),h.get("content-type"),h.get("cache-control"),t[:90]))
    rec("UD-24:"+lab,s in(400,401,404) or (lab in("percent-dash",) and s==200),"%s %s"%(s,err(j)))
# 25
s,h,j,t=call(P+C1+"?id="+MU+"&status=LOCKED&roles=x"); rec("UD-25",s==200 and j["data"]["id"]==C1,"%s id=%s"%(s,j["data"]["id"]==C1))
# 23
for m in ["POST","PUT","DELETE","PATCH"]:
    b=b"{}" if m!="DELETE" else None
    for lab,tk in [("admin",ADMIN),("none",None)]:
        s,h,j,t=call(P+C1,method=m,tok=tk,body=b,extra={"Content-Type":"application/json"} if b else None); print("  UD-23 %s %s -> %s %s"%(m,lab,s,err(j)))
        rec("UD-23:%s:%s"%(m,lab),s!=200,"%s %s"%(s,err(j)))
print("deeper:")
for p in [P+C1+"/roles",P+C1+"/x/y",P+"search/x"]:
    for tk in [ADMIN,None]:
        s,h,j,t=call(p,tok=tk); print("  ",p[-24:],"admin" if tk else "none",s,err(j))
print("post-state:",sql("select count(*), count(*) filter (where deleted_at is null), max(updated_at) from identity.users"), sql("select updated_at from identity.users where id='%s'"%C1))
json.dump([(i,o,n) for i,o,n in RES],open(os.environ.get("QA_OUT","/tmp/ud-results.json"),"w"))
print("FAILS:",[i for i,o,n in RES if not o])
