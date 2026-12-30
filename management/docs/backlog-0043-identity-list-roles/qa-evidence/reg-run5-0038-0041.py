import sys,os; sys.path.insert(0,os.path.dirname(os.path.abspath(__file__)))
from q import *
A=admin(str(uuid.uuid4())); RO=READONLY
u=mk(uname("rg"),roles=("STAFF",))
# 0038 GET /users
for nm,tk,ex in [("none","",401),("cust",CUST,403),("updonly",UPDONLY,403),("readonly",RO,200),("admin",A,200)]:
    s,h,j,t=call("/api/v1/users","GET",tok=tk); rec("RG-38 GET /users %s"%nm,s==ex,"%s %s"%(s,err(j)))
s,h,j,t=call("/api/v1/users?status=FOO","GET",tok=RO); rec("RG-38 bad status -> 400",s==400,"%s %s"%(s,err(j)))
# 0039 GET detail
s,h,j,t=call(P+u,"GET",tok=RO); rec("RG-39 GET detail 200",s==200 and nostore(h) and j["data"]["roles"]==["STAFF"],"%s"%s)
s,h,j,t=call(P+"abc","GET",tok=RO); rec("RG-39 GET abc 400",(s,err(j))==(400,"INVALID_UUID"),"%s %s"%(s,err(j)))
s,h,j,t=call(P+str(uuid.uuid4()),"GET",tok=RO); rec("RG-39 GET unknown 404",(s,err(j))==(404,"USER_NOT_FOUND"),"%s"%s)
d=mk(uname("rd"),deleted=True); s,h,j,t=call(P+d,"GET",tok=RO); rec("RG-39 GET soft-deleted 404",s==404,"%s"%s)
s,h,j,t=call(P+u,"GET",tok=CUST); rec("RG-39 GET cust 403",(s,err(j))==(403,"FORBIDDEN"),"%s"%s)
s,h,j,t=call(P+u,"GET",tok=""); rec("RG-39 GET none 401",s==401,"%s"%s)
# 0040/0041 PATCH
s,h,j,t=patch(u,{"email":"rg.%s@qa42.test"%secrets.token_hex(3)},tok=A); rec("RG-40 PATCH email 200",s==200 and nostore(h),"%s"%s)
s,h,j,t=patch(u,{"status":"LOCKED"},tok=admin(u)); rec("RG-40 PATCH self 403",(s,err(j))==(403,"SELF_UPDATE_NOT_ALLOWED"),"%s %s"%(s,err(j)))
x=mk(uname("rt"),tokens=2); s,h,j,t=patch(x,{"status":"LOCKED"},tok=A); rec("RG-41 PATCH LOCKED revokedSessions=2",s==200 and j["data"].get("revokedSessions")==2 and tokrows(x).startswith("0|"),"%s %s"%(s,t[:160]))
s,h,j,t=patch(x,{"status":"BOGUS"},tok=A); rec("RG-40 PATCH bad status 400",s==400,"%s %s"%(s,err(j)))
s,h,j,t=patch(u,{"email":"a@b.test"},tok=UPDONLY); rec("RG-40 PATCH with user:update only (no delete) 200",s==200,"%s"%s)
s,h,j,t=patch(u,{"email":"a@b.test"},tok=RO); rec("RG-40 PATCH read-only 403",(s,err(j))==(403,"FORBIDDEN"),"%s"%s)
neutralize_admins(); la=mk(uname("la"),roles=("ADMIN",)); s,h,j,t=patch(la,{"status":"LOCKED"},tok=A); rec("RG-41 PATCH lock last ADMIN 409",(s,err(j))==(409,"LAST_ACTIVE_ADMIN_PROTECTED"),"%s %s"%(s,err(j)))
# 405 matrix
for m in ["POST","PUT"]:
    for nm,tk,ex in [("none","",401),("cust",CUST,403),("admin",A,405)]:
        s,h,j,t=call(P+u,m,tok=tk,body={}); al=set(a.strip() for a in h.get("allow","").split(",")) if h.get("allow") else set()
        rec("RG-39 %s /users/{id} %s"%(m,nm),s==ex and (ex!=405 or al=={"GET","PATCH","DELETE"}),"%s allow=%s"%(s,h.get("allow")))
for m in ["POST","PUT","DELETE","PATCH"]:
    for nm,tk,ex in [("none","",401),("cust",CUST,403),("admin",A,405)]:
        s,h,j,t=call("/api/v1/users",m,tok=tk,body={"a":1} if m!="DELETE" else None); rec("RG-38 %s /users %s"%(m,nm),s==ex and (ex!=405 or h.get("allow")=="GET"),"%s allow=%s"%(s,h.get("allow")))
print("\nSUMMARY",sum(1 for r in RES if r[1]),"pass",sum(1 for r in RES if not r[1]),"fail")
