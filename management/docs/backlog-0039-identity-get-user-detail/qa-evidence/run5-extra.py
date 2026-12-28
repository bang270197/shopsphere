import sys; sys.path.insert(0,"/private/tmp/claude-502/-Users-nguyenngocbang-Main-vibecode-shopsphere-management/4c681eef-59d7-4a13-8a9c-76e34272312d/scratchpad/r2")
from ud import *
C1=uid("customer01")
op="Zm9vYmFyYmF6cXV4Zm9vYmFyYmF6cXV4Zm9vYmFyYmF6cXV4"[:43]
for m in("POST","PUT","PATCH","DELETE"):
    s,h,j,t=call(P+C1,m,tok=op); rec("UD-31 opaque refresh-shaped %s"%m,s==401 and err(j)=="UNSUPPORTED_TOKEN_TYPE" and "allow" not in h,"%s %s allow=%r"%(s,err(j),h.get("allow")))
    s,h,j,t=call("/api/v1/users",m,tok=op); rec("UD-35 opaque %s /users"%m,s==401 and err(j)=="UNSUPPORTED_TOKEN_TYPE","%s %s"%(s,err(j)))
# 0038 quick regression
s,h,j,t=call("/api/v1/users?size=5"); rec("0038 admin GET list",s==200 and nostore(h) and j["success"],"%s total=%s"%(s,j["data"].get("totalElements",j["data"].get("total")) if j else None))
s,h,j,t=call("/api/v1/users",tok=None); rec("0038 anon GET list",s==401 and err(j)=="MISSING_ACCESS_TOKEN",str(s))
s,h,j,t=call("/api/v1/users",tok=CUST); rec("0038 cust GET list",s==403,str(s))
s,h,j,t=call("/api/v1/users",tok=EXPIRED); rec("0038 expired GET list",s==401 and err(j)=="ACCESS_TOKEN_EXPIRED",str(s))
s,h,j,t=call("/api/v1/users?status=LOCKED&role=CUSTOMER&keyword=customer"); rec("0038 filters",s==200 and [i["username"] for i in j["data"]["items"]]==["customer02"] if s==200 and "items" in j["data"] else s==200,str(s)+" "+str([i.get("username") for i in j["data"].get("items",[])]) )
s,h,j,t=call("/api/v1/users?page=-1"); rec("0038 page=-1",s==400 and err(j)=="VALIDATION_ERROR",str(s)+" "+str(err(j)))
s,h,j,t=call("/api/v1/users",hdr=False); rec("0038 no msg id",s==400 and err(j)=="CLIENT_MESSAGE_ID_INVALID",str(s))
s,h,j,t=call(P+C1,hdr=False); rec("UD-22 no msg id",s==400 and err(j)=="CLIENT_MESSAGE_ID_INVALID",str(s))
s,h,j,t=call(P+C1,"POST",hdr=False); rec("405 w/o msg id -> 400 first",s==400 and err(j)=="CLIENT_MESSAGE_ID_INVALID",str(s))
s,h,j,t=call("/api/v1/users","POST",tok=None,hdr=False); rec("405 w/o msg id anon -> 400 first",s==400,str(s))
# other open endpoints unaffected
s,h,j,t=call("/actuator/health",tok=None); rec("health open",s==200,str(s))
s,h,j,t=call("/api/v1/auth/me","GET",tok=None); rec("auth/me anon 401",s==401,str(s))
s,h,j,t=call("/api/v1/auth/me","POST",tok=ADMIN); print("info auth/me POST admin ->",s,err(j),h.get("allow"))
s,h,j,t=call("/api/v1/auth/login","GET",tok=None); print("info auth/login GET anon ->",s,err(j),h.get("allow"))
bad=[r for r in RES if not r[1]]; print("TOTAL %d FAIL %d"%(len(RES),len(bad)))
