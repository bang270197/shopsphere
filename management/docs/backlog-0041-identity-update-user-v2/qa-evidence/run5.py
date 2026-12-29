import sys; sys.path.insert(0,".")
from q import *
A=admin(); u=mk(uname("rg"),roles=("STAFF",))
rec("RG-38 GET /users admin",*(lambda r:(r[0]==200 and nostore(r[1]) and r[2]["success"] and len(r[2]["data"])>0 if isinstance(r[2].get("data"),list) else r[0]==200,"%s keys=%s"%(r[0],list(r[2]["data"].keys()) if isinstance(r[2]["data"],dict) else "list")))(call("/api/v1/users?page=0&size=5","GET",tok=READONLY)))
r=call("/api/v1/users?page=0&size=5&sort=createdAt,desc","GET",tok=READONLY); print("   list sample:",r[3][:300])
for nm,tk,ex in [("none",None,401),("cust",CUST,403),("updonly",UPDONLY,403),("readonly",READONLY,200),("admin",A,200)]:
    s,h,j,t=call("/api/v1/users","GET",tok=tk); rec("RG-38 GET /users %s"%nm,s==ex,"%s %s"%(s,err(j)))
s,h,j,t=call("/api/v1/users?status=LOCKED&size=100","GET",tok=READONLY); rec("RG-38 filter status=LOCKED",s==200 and len(j["data"]["items"])>0 and all(x["status"]=="LOCKED" for x in j["data"]["items"]),"%s"%s)
s,h,j,t=call("/api/v1/users?status=FOO","GET",tok=READONLY); rec("RG-38 bad status -> 400",s==400,"%s %s"%(s,err(j)))
s,h,j,t=call("/api/v1/users?q=%s"%u[:0]+"qa40lock","GET",tok=READONLY); print("   search sample",s,t[:200])
# 39
s,h,j,t=call(P+u,"GET",tok=READONLY); rec("RG-39 GET detail 200",s==200 and nostore(h) and j["data"]["roles"]==["STAFF"],"%s"%s)
s,h,j,t=call(P+"abc","GET",tok=READONLY); rec("RG-39 GET abc 400",(s,err(j))==(400,"INVALID_UUID"),"%s %s"%(s,err(j)))
s,h,j,t=call(P+str(uuid.uuid4()),"GET",tok=READONLY); rec("RG-39 GET unknown 404",(s,err(j))==(404,"USER_NOT_FOUND"),"%s"%s)
d=mk(uname("rd"),deleted=True); s,h,j,t=call(P+d,"GET",tok=READONLY); rec("RG-39 GET soft-deleted 404",s==404,"%s"%s)
s,h,j,t=call(P+u,"GET",tok=CUST); rec("RG-39 GET cust 403",(s,err(j))==(403,"FORBIDDEN"),"%s"%s)
s,h,j,t=call(P+u,"GET",tok=None); rec("RG-39 GET none 401",s==401,"%s"%s)
# collection endpoint methods
for m in ["POST","PUT","DELETE","PATCH"]:
    for nm,tk,ex in [("none",None,401),("cust",CUST,403),("admin",A,405)]:
        s,h,j,t=call("/api/v1/users",m,tok=tk,body={"email":"a@b.test"} if m!="DELETE" else None); rec("RG-38 %s /users %s"%(m,nm),s==ex and (ex!=405 or h.get("allow")=="GET"),"%s allow=%s"%(s,h.get("allow")))
# PATCH id-less path variants
for pth in ["/api/v1/users/","/api/v1/users/%s/"%u,"/api/v1/users/%s/roles"%u,"/api/v1/users/%s/x"%u]:
    s,h,j,t=call(pth,"PATCH",tok=A,body={"email":"a@b.test"}); print("   PATCH",pth[-12:],"->",s,err(j),h.get("allow"))
# username policy points
for un in ["_abc","admin","root","Administrator","system","superuser","support","abcd","0000",".... ".strip(),"____"]:
    x=mk(uname("pl")); s,h,j,t=patch(x,{"username":un},tok=A)
    rg=call("/api/v1/auth/register","POST",tok=None,body={"username":un,"email":uname("e")+"@qa40.test","password":"Qa40Test@2026x","confirmPassword":"Qa40Test@2026x","fullName":"Qa Forty","phone":"0912345678"})
    print("   username %r: PATCH->%s %s | REGISTER->%s %s"%(un,s,err(j),rg[0],err(rg[2])))
print("\n%d PASS / %d FAIL"%(sum(1 for r in RES if r[1]),sum(1 for r in RES if not r[1])))
