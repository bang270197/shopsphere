import sys,os; sys.path.insert(0,os.path.dirname(os.path.abspath(__file__)))
from q import *
FMT='YYYY-MM-DD"T"HH24:MI:SS.MS"Z"'
def expected():
    out=sql("""select coalesce(json_agg(json_build_object('id',id,'code',code,'name',name,'description',description,'isSystem',is_system,'isAssignable',is_assignable,
      'createdAt',to_char(created_at at time zone 'UTC','%s'),'updatedAt',to_char(updated_at at time zone 'UTC','%s')) order by created_at, code collate "C"),'[]'::json) from identity.roles where deleted_at is null"""%(FMT,FMT))
    return json.loads(out.replace('.000Z"','Z"'))
def snap(): return sql("select count(*)||'|'||md5(string_agg(x::text,',' order by x::text)) from identity.roles x")
def perms_db(code): return sql("select coalesce(json_agg(p.code order by p.code),'[]') from identity.role_permissions rp join identity.roles r on r.id=rp.role_id join identity.permissions p on p.id=rp.permission_id where r.code='%s' and rp.deleted_at is null and p.deleted_at is null and r.deleted_at is null"%code)
# tokens from the real DB permissions
DBADMIN=jwt(json.loads(perms_db("ADMIN")),["ADMIN"]); DBSTAFF=jwt(json.loads(perms_db("STAFF")),["STAFF"]); DBCUST=jwt(json.loads(perms_db("CUSTOMER")),["CUSTOMER"])
base=snap()
# XR-01, XR-13, XR-15, XR-16
s,h,j,t=call(tok=DBADMIN)
codes=[x["code"] for x in j["data"]]
rec("XR-01",s==200 and j["success"] is True and isinstance(j["data"],list) and codes==["ADMIN","CUSTOMER","STAFF"] and j["data"]==expected(),"%s codes=%s equals-DB=%s"%(s,codes,j["data"]==expected()))
rec("XR-13",all(set(x)==K8 for x in j["data"]) and set(j)=={"success","data","timestamp"} and not re.search(r"permission|deletedAt|version|deleted_at",t),"keys=%s top=%s"%(sorted(j["data"][0]),sorted(j)))
rec("XR-15",all(ISO.match(x["createdAt"]) and ISO.match(x["updatedAt"]) for x in j["data"]) and ISO.match(j["timestamp"]) is not None,"createdAt=%s timestamp=%s"%(j["data"][0]["createdAt"],j["timestamp"]))
rec("XR-16a",nostore(h),"200 cache-control=%s"%h.get("cache-control"))
rec("XR-01b (types / assignable true as DB)",all(type(x["isSystem"]) is bool and type(x["isAssignable"]) is bool for x in j["data"]) and all(x["isSystem"] and x["isAssignable"] for x in j["data"]) and j["data"][0]["description"]=="Quản trị viên, đặc quyền cao nhất","ADMIN isAssignable=%s (ADR0029 pt4)"%j["data"][0]["isAssignable"])
# XR-02/03/04 403
bad=[("OLD-ADMIN(no role:read)",OLDADMIN),("role:manage only",MANAGEONLY),("empty perms",jwt([],["ADMIN"])),("ROLE:READ uppercase",jwt(["ROLE:READ"],["ADMIN"])),("role:read2",jwt(["role:read2"],["ADMIN"])),("role:*",jwt(["role:*"],["ADMIN"]))]
r=[(n,call(tok=tk)) for n,tk in bad]
rec("XR-02",all(d(x[1])==(403,"FORBIDDEN") and nostore(x[1][1]) for x in r),"; ".join("%s=%s"%(n,d(x)) for n,x in r))
rs=call(tok=DBSTAFF); rec("XR-03",d(rs)==(403,"FORBIDDEN") and nostore(rs[1]),"STAFF (DB perms %s) -> %s"%(perms_db("STAFF"),d(rs)))
rc=call(tok=DBCUST); rec("XR-04",d(rc)==(403,"FORBIDDEN") and nostore(rc[1]),"CUSTOMER (DB perms %s) -> %s"%(perms_db("CUSTOMER"),d(rc)))
rec("XR-02b (token without a valid perms claim: verifier-level, informational)",d(call(tok=jwt(None,["ADMIN"])))==(401,"UNSUPPORTED_TOKEN_TYPE") and d(call(tok=jwt("role:read",["ADMIN"])))[0]==401,"no perms claim -> %s ; perms as string -> %s"%(d(call(tok=jwt(None,["ADMIN"]))),d(call(tok=jwt("role:read",["ADMIN"])))))
rec("XR-16b",all(nostore(x[1][1]) for x in r) and nostore(rs[1]) and nostore(rc[1]),"403 no-store")
rec("XR-04b (role:read without ADMIN role -> permission-only, ADR0029 pt2)",call(tok=ONLYREAD)[0]==200,"CUSTOMER-role token with role:read -> %s"%call(tok=ONLYREAD)[0])
# XR-05..07
r=[call(tok=""),call(tok="garbage.not.jwt"),call(tok=EXPIRED),call(tok=b64(secrets.token_bytes(32))),call(tok=jwt(ADMIN_PERMS,["ADMIN"],secret=b"wrong-secret-wrong-secret-wrong-secret-xx")),call(tok=jwt(ADMIN_PERMS,["ADMIN"],iss="evil")),call(tok="",auth="Basic YTpi"),call(tok="",auth="Bearer"),call(tok="",auth="Bearer ")]
print([d(x) for x in r])
exp=[(401,"MISSING_ACCESS_TOKEN"),(401,"INVALID_ACCESS_TOKEN"),(401,"ACCESS_TOKEN_EXPIRED"),(401,"UNSUPPORTED_TOKEN_TYPE"),(401,"INVALID_ACCESS_TOKEN")]
rec("XR-05",d(r[0])==exp[0] and nostore(r[0][1]),str(d(r[0])))
rec("XR-06",d(r[2])==exp[2] and nostore(r[2][1]),str(d(r[2])))
rec("XR-07",[d(r[1]),d(r[3]),d(r[4])]==[exp[1],exp[3],exp[4]] and all(nostore(x[1]) for x in r[:5]),str([d(x) for x in r[1:5]]))
rec("XR-07b (extra token variants, informational)",True,"iss=evil %s | Basic %s | 'Bearer' %s | 'Bearer ' %s"%(d(r[5]),d(r[6]),d(r[7]),d(r[8])))
# XR-17
c=[call(hdr=False),call(hdr=False,tok=""),call(hdr=False,tok="garbage"),call(hdr="bad"),call(hdr=""),call(hdr="x-2026"),call(hdr="qa43-20261230015505297 "),call(tok="",hdr=False),call(tok="garbage",hdr=False,method="POST")]
rec("XR-17",all(d(x)==(400,"CLIENT_MESSAGE_ID_INVALID") for x in c[:5]) and d(call(tok=""))==(401,"MISSING_ACCESS_TOKEN"),"missing/with no tok/garbage tok/bad/empty -> %s ; POST+garbage+missing -> %s; 400 no-store=%s"%([d(x) for x in c[:5]],d(c[8]),nostore(c[0][1])))
print("  header variants:",[d(x) for x in c[5:8]])
# XR-19 query strings
qs=["?page=1&keyword=x&sort=name","?page=-1&size=abc","?size=0","?id=1%27%20or%201=1--","?code=ADMIN","?%00","?a="+"x"*3000,"?deleted=true&includeDeleted=true","?q=%3Cscript%3Ealert(1)%3C/script%3E"]
ok=True; notes=[]
for q in qs:
    s,h,j,t=call(P+q,tok=DBADMIN); same=(s==200 and j["data"]==expected()); ok&=same; notes.append("%s:%s"%(q[:18],s)); 
    if "script" in q or "1=1" in q: ok&= ("alert(1)" not in t and "or 1=1" not in t and "1%27" not in t and "<script" not in t)
rec("XR-19",ok,"all 200 same as no-params, no echo: "+", ".join(notes))
# XR-20 405
rows=[]; ok=True
# UPDATED for ticket 0044 / ADR 0030: POST is now a real operation (role:manage). Other methods -> 405 Allow {GET, POST};
# POST by an ADMIN with an empty/invalid body must be 400 and write nothing.
for m in ["PUT","PATCH","DELETE"]:
    for body in (None,{"code":"X"}):
        s,h,j,t=call(method=m,tok=DBADMIN,body=body,ctype="application/json" if body else None); al=set(x.strip() for x in (h.get("allow") or "").split(",")); ok&=(s==405 and err(j)=="METHOD_NOT_ALLOWED" and al=={"GET","POST"} and nostore(h)); rows.append("%s:%s/%s"%(m,s,h.get("allow")))
for body,exp in ((None,"INVALID_REQUEST"),({"code":"X"},"VALIDATION_ERROR")):
    s,h,j,t=call(method="POST",tok=DBADMIN,body=body,ctype="application/json"); ok&=((s,err(j))==(400,exp)); rows.append("POST:%s/%s"%(s,err(j)))
rec("XR-20",ok,"admin: "+", ".join(rows))
o=[]
for m in ["POST","PUT","PATCH","DELETE"]:
    a=call(method=m,tok=""); b=call(method=m,tok=DBSTAFF); c2=call(method=m,tok="garbage")
    o.append((m,d(a),d(b),d(c2)))
rec("XR-20b order 401->403->405",all(x[1]==(401,"MISSING_ACCESS_TOKEN") and x[2]==(403,"FORBIDDEN") and x[3]==(401,"INVALID_ACCESS_TOKEN") for x in o),str(o[0]))
rec("XR-20c data untouched by 405s",snap()==base,"roles snapshot same: %s"%(snap()==base))
# extra routes
ex=[]
for path,meth in [("/api/v1/roles/","GET"),("/api/v1/roles/"+str(uuid.uuid4()),"GET"),("/api/v1/roles/ADMIN","GET"),("/api/v1/roles//","GET"),("/api/v1/roles/permissions","GET"),("/api/v1/Roles","GET"),("/api/v2/roles","GET"),("/roles","GET"),("/api/v1/roles","HEAD"),("/api/v1/roles","OPTIONS"),("/api/v1/roles;x=1","GET"),("/api/v1/roles.json","GET")]:
    a=call(path,meth,tok=DBADMIN); b=call(path,meth,tok=""); c3=call(path,meth,tok=DBSTAFF)
    ex.append("%s %s admin=%s anon=%s staff=%s allow=%s"%(meth,path,d(a),d(b),d(c3),a[1].get("allow")))
open(os.environ.get("QA_OUT","/dev/null")+".routes","w").write("\n".join(ex)); print("\n".join("  "+x for x in ex))
# Accept header variants
for acc in ["application/json","text/xml","*/*","text/html"]:
    s,h,j,t=call(tok=DBADMIN,extra={"Accept":acc}); print("  Accept",acc,s,h.get("content-type"))
