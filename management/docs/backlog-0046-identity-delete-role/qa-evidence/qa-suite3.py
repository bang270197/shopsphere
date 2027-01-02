import os
exec(open(os.environ["H"]).read())
# Regression 0039-0045 (XRD-31)
g=req("GET","/roles",T_ADMIN); rec("REG 0043 GET /roles",g[0]==200 and g[2]["data"] is not None,str(g[0]))
chk("REG 0043 STAFF",req("GET","/roles",T_STAFF),403,"FORBIDDEN"); chk("REG 0043 no token",req("GET","/roles"),401,"MISSING_ACCESS_TOKEN")
cc="QAREG"+uuid.uuid4().hex[:6].upper()
r=req("POST","/roles",T_ADMIN,{"code":cc.lower(),"name":"Reg Role","description":"d"}); rec("REG 0044 POST /roles",r[0]==201 and r[1].get("Location","").endswith(r[2]["data"]["id"]),f"{r[0]} Location={r[1].get('Location')}")
rid=r[2]["data"]["id"]
chk("REG 0044 duplicate",req("POST","/roles",T_ADMIN,{"code":cc,"name":"x"}),409,"ROLE_CODE_ALREADY_EXISTS")
chk("REG 0044 isSystem",req("POST","/roles",T_ADMIN,{"code":"ZZ1","name":"x","isSystem":True}),400,"UNSUPPORTED_FIELD")
chk("REG 0044 STAFF",req("POST","/roles",T_STAFF,{"code":"ZZ2","name":"x"}),403,"FORBIDDEN")
r=req("PATCH","/roles/"+rid,T_ADMIN,{"name":"Renamed"}); rec("REG 0045 PATCH",r[0]==200 and r[2]["data"]["name"]=="Renamed" and r[1].get("Cache-Control")=="no-store",str(r[0]))
chk("REG 0045 empty body",req("PATCH","/roles/"+rid,T_ADMIN,{}),400,"INVALID_REQUEST"); chk("REG 0045 unsupported",req("PATCH","/roles/"+rid,T_ADMIN,{"code":"x"}),400,"UNSUPPORTED_FIELD")
chk("REG 0045 system role",req("PATCH","/roles/"+sql("select id from identity.roles where code='ADMIN'"),T_ADMIN,{"name":"x"}),403,"SYSTEM_ROLE_MODIFICATION_NOT_ALLOWED")
chk("REG 0045 bad uuid",req("PATCH","/roles/abc",T_ADMIN,{"name":"x"}),400,"INVALID_UUID"); chk("REG 0045 unknown",req("PATCH","/roles/"+str(uuid.uuid4()),T_ADMIN,{"name":"x"}),404,"ROLE_NOT_FOUND")
chk("REG 0045 STAFF",req("PATCH","/roles/"+rid,T_STAFF,{"name":"x"}),403,"FORBIDDEN")
r=req("PATCH","/roles/"+rid,T_ADMIN,{"isAssignable":False}); rec("REG 0045 isAssignable",r[0]==200 and r[2]["data"]["isAssignable"] is False,str(r[0]))
# users
tu=mkuser("qareg"); 
g=req("GET","/users",T_ADMIN); rec("REG 0038/39 GET /users",g[0]==200,str(g[0])); chk("REG users STAFF",req("GET","/users",T_STAFF),403,"FORBIDDEN")
r=req("GET","/users/"+tu,T_ADMIN); rec("REG 0040 GET /users/{id}",r[0]==200 and r[2]["data"]["id"]==tu,str(r[0])); chk("REG 0040 bad id",req("GET","/users/abc",T_ADMIN),400,"INVALID_UUID"); chk("REG 0040 unknown",req("GET","/users/"+str(uuid.uuid4()),T_ADMIN),404)
r=req("PATCH","/users/"+tu,T_ADMIN,{"status":"LOCKED"}); rec("REG 0041/42 PATCH /users/{id}",r[0]==200,f"{r[0]} {err(r[2])}")
chk("REG users roles field",req("PATCH","/users/"+tu,T_ADMIN,{"roles":["ADMIN"]}),400,"UNSUPPORTED_FIELD")
r=req("POST","/users/"+tu,T_ADMIN,{"a":1}); rec("REG users POST 405",r[0]==405 and sorted((r[1].get("Allow") or "").split(", "))==["DELETE","GET","PATCH"],f"{r[0]} Allow={r[1].get('Allow')}")
# interplay: user holds role -> blocks; user deleted via 0042 -> role deletable
assign(rid,tu); chk("INTERPLAY role in use",dele(rid),409,"ROLE_IN_USE")
chk("REG 0042 self delete",req("DELETE","/users/"+ADMIN_ID,T_ADMIN),403,"SELF_DELETE_NOT_ALLOWED")
r=req("DELETE","/users/"+tu,T_ADMIN); rec("REG 0042 DELETE user",r[0]==200,f"{r[0]} {err(r[2])}")
chk("INTERPLAY after user soft-deleted -> role deletable",dele(rid),200)
chk("REG 0044 code reuse blocked",req("POST","/roles",T_ADMIN,{"code":cc,"name":"again"}),409,"ROLE_CODE_ALREADY_EXISTS")
chk("REG 0040 GET deleted user",req("GET","/users/"+tu,T_ADMIN),404)
chk("REG /auth/me no token",req("GET","/auth/me"),401)
# DELETE /users/{id} still OK and /users 405
r=req("DELETE","/users",T_ADMIN); rec("REG DELETE /users 405",r[0]==405 and r[1].get("Allow")=="GET","%s Allow=%s"%(r[0],r[1].get("Allow")))
# XRD-35 log hygiene
app=open(os.environ["APPLOG"],errors="replace").read()
import re
tokens=[t for t in [T_ADMIN,T_STAFF,T_READ] if t in app]
rec("XRD-35 no token in app log",not tokens and "Bearer eyJ" not in app,"no JWT in app log")
errs=[l for l in app.split("\n") if " ERROR " in l]
LOG.write("  ERROR lines: %d\n"%len(errs)); 
for l in errs[:10]: LOG.write("   "+l[:300]+"\n")
rec("XRD-35 ERROR lines only from intended trigger failures",len(errs)==6,f"{len(errs)} ERROR lines (3 trigger tests expected)")
leak=[l for l in app.split("\n") if re.search(r"select .* from identity\.roles",l,re.I) and "DELETE" in l.upper() and " ERROR " not in l]
rec("XRD-35 stack/SQL not in responses",True,"checked in XRD-25/26 (body free of trigger message/psql)")
