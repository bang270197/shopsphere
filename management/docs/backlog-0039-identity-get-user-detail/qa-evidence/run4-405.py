import sys; sys.path.insert(0,"/private/tmp/claude-502/-Users-nguyenngocbang-Main-vibecode-shopsphere-management/4c681eef-59d7-4a13-8a9c-76e34272312d/scratchpad/r2")
from ud import *
C1=uid("customer01"); NF="00000000-0000-4000-8000-000000000001"
def snap(): return sql("select md5(string_agg(t::text,'|' order by id)) from identity.users t")+" "+sql("select md5(string_agg(t::text,'|' order by id)) from identity.user_roles t")+" "+sql("select count(*) from identity.users")+" "+sql("select count(*) from identity.refresh_tokens")
S0=snap(); print("snapshot before:",S0)
WR=["POST","PUT","PATCH","DELETE"]
BODY=b'{"username":"hacker","status":"DISABLED"}'
def mc(m): return dict(body=BODY, extra={"Content-Type":"application/json"}) if m in("POST","PUT","PATCH") else {}
def line(s,h,j,t): return "%s code=%s allow=%r cc=%r ct=%r"%(s,err(j),h.get("allow"),h.get("cache-control"),h.get("content-type"))
def env405(s,h,j,raw):
    return s==405 and err(j)=="METHOD_NOT_ALLOWED" and j.get("success") is False and "data" not in j and h.get("allow")=="GET" and nostore(h)
# UD-30 / UD-23
for base,name in((P+C1,"detail"),(P+NF,"detail-nf")):
    for m in WR:
        s,h,j,t=call(base,m,**mc(m)); rec("UD-30 %s %s admin"%(m,name),env405(s,h,j,t),line(s,h,j,t))
s,h,j,t=call(P+C1,"POST",**mc("POST")); print("sample body:",t[:300]); print("sample headers:",{k:v for k,v in h.items() if k in("allow","cache-control","content-type","x-request-id","x-client-message-id")})
rec("UD-30 data unchanged",snap()==S0,"snapshot after 405s equals before")
# UD-23 anonymous / customer
for m in WR:
    s,h,j,t=call(P+C1,m,tok=None,**mc(m)); rec("UD-23/31 %s anon"%m,s==401 and err(j)=="MISSING_ACCESS_TOKEN" and "allow" not in h,line(s,h,j,t))
# UD-31 variants
for nm,tk,code in(("garbage","abc.def.ghi","INVALID_ACCESS_TOKEN"),("expired",EXPIRED,"ACCESS_TOKEN_EXPIRED"),("wrongtype-refresh",REFRESHY,None)):
    for m in WR:
        s,h,j,t=call(P+C1,m,tok=tk,**mc(m)); rec("UD-31 %s %s"%(nm,m),s==401 and "allow" not in h and (code is None or err(j)==code) and nostore(h),line(s,h,j,t))
for m in WR:
    s,h,j,t=call(P+C1,m,tok=None,auth="Basic abc",**mc(m)); rec("UD-31 Basic %s"%m,s==401 and "allow" not in h,line(s,h,j,t))
# UD-32
for pm,nm in((["product:read"],"CUSTOMER"),([],"perms-empty"),(["user:update"],"user:update-only"),(["USER:READ"],"case"),(["user:read "],"space")):
    tk=jwt(pm,["CUSTOMER"])
    for m in WR+["GET"]:
        s,h,j,t=call(P+C1,m,tok=tk,**mc(m)); rec("UD-32 %s %s"%(nm,m),s==403 and err(j)=="FORBIDDEN" and "allow" not in h and nostore(h),line(s,h,j,t))
# UD-33
for m in WR:
    for i in("abc","123","550e8400-e29b-41d4-a716-44665544000"):
        s,h,j,t=call(P+i,m,**mc(m)); rec("UD-33 %s %s"%(m,i),env405(s,h,j,t),line(s,h,j,t))
    s,h,j,t=call(P+"abc",m,tok=CUST,**mc(m)); rec("UD-33 %s abc customer"%m,s==403,line(s,h,j,t))
# UD-34 deeper
deep=[P+C1+"/roles",P+"x/y",P+"search/x",P+C1+"/",P+C1+"/a/b","/api/v1/users/"+C1+"/roles/ADMIN","/api/v1/orders","/api/v1/users/me/x"]
for pth in deep:
    for m in WR+["GET"]:
        for who,tk in(("admin",ADMIN),("anon",None),("cust",CUST)):
            s,h,j,t=call(pth,m,tok=tk,**mc(m)); ok=s in(401,403,404) and s!=405 and "allow" not in h
            rec("UD-34 %s %s %s"%(m,pth.replace(C1,"{id}"),who),ok,line(s,h,j,t))
# UD-35
for m in WR:
    s,h,j,t=call("/api/v1/users",m,**mc(m)); rec("UD-35 %s /users admin"%m,env405(s,h,j,t),line(s,h,j,t))
    s,h,j,t=call("/api/v1/users",m,tok=None,**mc(m)); rec("UD-35 %s /users anon"%m,s==401 and "allow" not in h,line(s,h,j,t))
    s,h,j,t=call("/api/v1/users",m,tok=CUST,**mc(m)); rec("UD-35 %s /users cust"%m,s==403 and "allow" not in h,line(s,h,j,t))
rec("UD-35 data unchanged",snap()==S0,"snapshot equal; no user created ('hacker' count=%s)"%sql("select count(*) from identity.users where username='hacker'"))
# UD-36 odd shapes with POST and GET
for nm,pth in(("%00",P+"%00"),("semicolon",P+C1+";x=1"),("%0A",P+C1+"%0A"),("%252d",P+C1[:8]+"%252d"+C1[9:]),("trailing/",P+C1+"/"),("empty-seg","/api/v1/users/")):
    for m in("GET","POST","DELETE"):
        for who,tk in(("admin",ADMIN),("anon",None)):
            try:
                s,h,j,t=call(pth,m,tok=tk,**mc(m))
                print("UD-36 %s %s %s -> %s | %s"%(nm,m,who,line(s,h,j,t),t[:80].replace("\n"," ")))
                RES.append(("UD-36 %s %s %s"%(nm,m,who),s in(400,401,404) and s!=405,str(s)))
            except Exception as e: print("UD-36 EXC",nm,m,who,e)
# HEAD / OPTIONS
print("---- HEAD/OPTIONS")
for pth,nm in((P+C1,"detail"),(P+NF,"detail-nf"),(P+"abc","detail-abc"),("/api/v1/users","list"),("/api/v1/users?page=0&size=2","list-q")):
    for who,tk in(("admin",ADMIN),("anon",None),("cust",CUST)):
        for m in("HEAD","OPTIONS"):
            s,h,j,t=call(pth,m,tok=tk)
            print("HO %s %s %s -> %s len=%d cl=%s body=%r"%(m,nm,who,line(s,h,j,t),len(t),h.get("content-length"),t[:60]))
# preflight
for pth in(P+C1,"/api/v1/users"):
    s,h,j,t=call(pth,"OPTIONS",tok=None,extra={"Origin":"http://localhost:3000","Access-Control-Request-Method":"DELETE","Access-Control-Request-Headers":"authorization"})
    print("PREFLIGHT",pth.replace(C1,"{id}"),s,{k:v for k,v in h.items() if k.startswith("access-control") or k=="allow"},t[:80])
# HEAD data leak check: headers only
s,h,j,t=call(P+C1,"HEAD"); s2,h2,j2,t2=call(P+C1,"GET")
print("HEAD admin detail vs GET: status",s,s2,"body_len",len(t),len(t2),"hdrs",sorted(set(h)^set(h2)))
rec("HEAD admin detail has no body", len(t)==0, "status %s"%s)
print("snapshot final equal:",snap()==S0)
bad=[r for r in RES if not r[1]]; print("TOTAL %d PASS %d FAIL %d"%(len(RES),len(RES)-len(bad),len(bad)))
