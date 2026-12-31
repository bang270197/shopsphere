import sys,os; sys.path.insert(0,os.path.dirname(os.path.abspath(__file__)))
from q import *
def uc(p="QA"): return p+"_"+secrets.token_hex(4).upper()
def roles_n(where="true"): return int(sql("select count(*) from identity.roles where %s"%where))
def ev_n(code=None): return int(sql("select count(*) from identity.user_security_events where event_type='ROLE_CREATED'"+(" and metadata->>'roleCode'='%s'"%code if code else "")))
def post(body,tok=ADMIN,**kw): return call(P,"POST",tok=tok,body=body,**kw)
def bad(i,r,code,rows0=None,extra=""):
    ok=(r[0],err(r[2]))==code and (rows0 is None or roles_n()==rows0)
    rec(i,ok,"%s %s%s"%(r[0],err(r[2]),extra)); return ok
SYS_BEFORE=roles_n(); EV0=ev_n()
# ---- XC-01 / 13 / 14 / 26 / 25
c=uc("ORDER"); sub=str(uuid.uuid4()); tk=jwt(ADMIN_PERMS,["ADMIN"],sub=sub)
r=post({"code":c,"name":"Order Manager","description":"Quan ly don hang"},tok=tk)
d=(r[2] or {}).get("data",{})
rec("XC-01 201 shape",r[0]==201 and set(d)==K8 and d["isSystem"] is False and d["isAssignable"] is True and d["code"]==c and d["name"]=="Order Manager" and d["description"]=="Quan ly don hang" and set(r[2])=={"success","data","timestamp"} and r[2]["success"] is True,"%s keys=%s"%(r[0],sorted(d)))
rec("XC-01 Location+no-store",r[1].get("location")=="/api/v1/roles/"+d.get("id","?") and nostore(r[1]),"Location=%s CC=%s"%(r[1].get("location"),r[1].get("cache-control")))
rec("XC-01 DB 1 row",roles_n("code='%s' and deleted_at is null and is_system=false and is_assignable=true"%c)==1 and roles_n("upper(code)='%s'"%c)==1,"")
rec("XC-26 ISO times, createdAt==updatedAt",bool(ISO.match(d.get("createdAt","")) and ISO.match(d.get("updatedAt","")) and ISO.match(r[2]["timestamp"])) and d["createdAt"]==d["updatedAt"],"%s %s"%(d.get("createdAt"),r[2].get("timestamp")))
dbt=sql("select (created_at=updated_at)::text||'|'||to_char(created_at at time zone 'UTC','YYYY-MM-DD\"T\"HH24:MI:SS.MS')||'|'||id from identity.roles where code='%s'"%c).split("|")
rec("XC-26 DB created_at=updated_at, matches API",dbt[0]=="true" and d["createdAt"].startswith(dbt[1][:19]) and dbt[2]==d["id"],dbt[0])
# XC-21 audit
a=sql("select count(*)||'|'||coalesce(max(user_id::text),'NULL')||'|'||max(actor_user_id::text)||'|'||max(result)||'|'||max(metadata::text) from identity.user_security_events where event_type='ROLE_CREATED' and metadata->>'roleCode'='%s'"%c).split("|",4)
m=json.loads(a[4])
rec("XC-21 audit one row",a[0]=="1" and a[1]=="NULL" and a[2]==sub and a[3]=="SUCCESS" and m.get("roleId")==d["id"] and m.get("roleCode")==c and m.get("roleName")=="Order Manager" and m.get("isSystem") is False,"metadata keys=%s"%sorted(m))
rec("XC-21 audit no secrets",not re.search(r"eyJ|Bearer|secret|password",json.dumps(m),re.I),"%s"%json.dumps(m)[:200])
print("AUDIT-ROW",sql("select event_type,result,user_id,actor_user_id is not null,metadata::text,description from identity.user_security_events where metadata->>'roleCode'='%s'"%c))
rec("XC-25 no role_permissions",sql("select count(*) from identity.role_permissions where role_id='%s'"%d["id"])=="0","")
g=call(tok=ADMIN); gd=[x for x in g[2]["data"] if x["id"]==d["id"]]
rec("XC-25 appears in GET /roles (200, same object)",g[0]==200 and len(gd)==1 and gd[0]==d,"%s"%g[0])
# XC-13 trim / XC-14 upper
c2=uc("TRIM"); r=post({"code":"  %s  "%c2.lower(),"name":"  Order Manager 2  ","description":"  desc  "})
rec("XC-13/14 trim+UPPER",r[0]==201 and r[2]["data"]["code"]==c2 and r[2]["data"]["name"]=="Order Manager 2" and r[2]["data"]["description"]=="desc","%s %s"%(r[0],(r[2] or {}).get("data")))
for ws in ["\t","\n","\r\n"," \t\n "]:
    c3=uc("WS"); r=post({"code":ws+c3.lower()+ws,"name":ws+"N"+ws}); rec("XC-13 trim ws %r"%ws,r[0]==201 and r[2]["data"]["code"]==c3 and r[2]["data"]["name"]=="N","%s"%r[0])
c3=uc("MIX"); r=post({"code":c3.title(),"name":"mixed"}); rec("XC-14 MixedCase -> upper",r[0]==201 and r[2]["data"]["code"]==c3.upper(),"%s %s"%(r[0],(r[2] or {}).get("data",{}).get("code")))
# description variants
for nm,body,exp in [("absent",{"code":uc(),"name":"n"},None),("null",{"code":uc(),"name":"n","description":None},None),("empty",{"code":uc(),"name":"n","description":""},None),("blank",{"code":uc(),"name":"n","description":"   \t "},None)]:
    r=post(body); rec("XC-12 description %s -> null (key present)"%nm,r[0]==201 and "description" in r[2]["data"] and r[2]["data"]["description"] is None and sql("select description is null from identity.roles where id='%s'"%r[2]["data"]["id"])=="t","%s"%r[0])
# ---- boundaries
def L(n): return "A"*n
r=post({"code":L(4),"name":"n"}) ; rec("XC-10 code len 4 -> 201 (or 409 if rerun)",r[0] in(201,409),"%s"%r[0])
r=post({"code":uc("B50")+L(50-len(uc("B50")) if False else 0),"name":"n"})
c50=("Z"+secrets.token_hex(25).upper())[:50]; r=post({"code":c50,"name":"n"}); rec("XC-10 code len 50 -> 201",r[0]==201 and len(r[2]["data"]["code"])==50,"%s"%r[0])
n0=roles_n()
for nm,cd in [("len3","ORD"),("len51",L(51)),("hyphen","ORDER-MANAGER"),("space","ORDER MANAGER"),("at","ORDER@X"),("dot","ORDER.MGR"),("slash","ORDER/MGR"),("vi","ĐƠN_HÀNG"),("cjk","订单管理员"),("emoji","ORDER_😀_X"),("fullwidth","ＯＲＤＥＲ_MGR"),("sharp_s","ORDERß_MGR"),("dotless_i","ORDERı_MGR"),("lig_fi","ORDERﬁ_MGR"),("kelvin_U+212A","ORDER_\u212aMGR"),("turkish_dotted_I","ORDER\u0130_MGR"),("nul","ORDER\u0000MGR"),("nbsp_lead"," ORDER_MGR"),("inner_nl","ORDER\nMGR"),("empty",""),("blank","   ")]:
    r=post({"code":cd,"name":"n"}); bad("XC-10 code %s"%nm,r,(400,"VALIDATION_ERROR"),n0)
bad("XC-11 name 101",post({"code":uc(),"name":L(101)}),(400,"VALIDATION_ERROR"),n0)
bad("XC-11 name blank",post({"code":uc(),"name":"   "}),(400,"VALIDATION_ERROR"),n0)
bad("XC-11 name empty",post({"code":uc(),"name":""}),(400,"VALIDATION_ERROR"),n0)
bad("XC-11 name 101 after... 100+pad is ok? (101 non-ws)",post({"code":uc(),"name":L(100)+"B"}),(400,"VALIDATION_ERROR"),n0)
r=post({"code":uc(),"name":L(100)}); rec("XC-11 name 100 -> 201",r[0]==201 and len(r[2]["data"]["name"])==100,"%s"%r[0])
r=post({"code":uc(),"name":"  "+L(100)+"  "}); rec("XC-11 name 100 padded -> 201 trimmed",r[0]==201 and len(r[2]["data"]["name"])==100,"%s"%r[0])
bad("XC-12 desc 256",post({"code":uc(),"name":"n","description":L(256)}),(400,"VALIDATION_ERROR"),roles_n())
r=post({"code":uc(),"name":"n","description":L(255)}); rec("XC-12 desc 255 -> 201",r[0]==201 and len(r[2]["data"]["description"])==255,"%s"%r[0])
r=post({"code":uc(),"name":"n","description":" "+L(255)+" "}); rec("XC-12 desc 255 padded -> 201",r[0]==201,"%s"%r[0])
r=post({"code":uc(),"name":"Tên vai trò Tiếng Việt ĐƯỜNG","description":"Mô tả: 日本語 ñ"}); rec("QA-01 unicode name/desc round trip",r[0]==201 and r[2]["data"]["name"]=="Tên vai trò Tiếng Việt ĐƯỜNG" and sql("select name from identity.roles where id='%s'"%r[2]["data"]["id"])=="Tên vai trò Tiếng Việt ĐƯỜNG","%s"%r[0])
# multi-codepoint
n1=roles_n(); r=post({"code":uc(),"name":"😀"*60}); rec("QA-02 name 60 emoji (120 UTF-16 units, 60 codepoints) no 500",r[0] in(201,400) and r[0]!=500,"%s %s"%(r[0],err(r[2])))
r=post({"code":uc(),"name":"n\u0000x"}); print("NOTE: QA-03 expectation = 400 VALIDATION_ERROR, never 500");rec("QA-03 name with NUL -> not 500",r[0]!=500,"%s %s"%(r[0],err(r[2])))
r=post({"code":uc(),"name":"n","description":"d\u0000x"}); rec("QA-03 description with NUL -> not 500",r[0]!=500,"%s %s"%(r[0],err(r[2])))
r=post('{"code":"%s","name":"lone\\ud800surrogate"}'%uc(),ctype="application/json"); rec("QA-04 lone surrogate in name -> not 500",r[0]!=500,"%s %s"%(r[0],err(r[2])))
# ---- XC-07 body forms
n0=roles_n()
r=call(P,"POST"); bad("XC-07 no body no ctype",r,(400,"INVALID_REQUEST"),n0," (415 also seen?)") if r[0]!=415 else rec("XC-07 no body no ctype",True,"415 (ctype)")
r=call(P,"POST",ctype="application/json"); bad("XC-07 no body",r,(400,"INVALID_REQUEST"),n0)
for nm,b in [("empty string",""),("{",'{'),("broken json",'{"code":'),("array",'[]'),("array of obj",'[{"code":"ABCD","name":"n"}]'),("null",'null'),("string",'"abc"'),("number",'123'),("true",'true'),("trailing junk",'{"code":"ABCDE","name":"n"} x'),("two objects",'{"code":"ABCDE","name":"n"}{"a":1}'),("single quotes","{'code':'ABCDE','name':'n'}"),("duplicate key",'{"code":"AAAA1","code":"BBBB2","name":"n"}')]:
    r=post(b,ctype="application/json"); 
    if nm=="duplicate key": rec("QA-05 duplicate JSON key (record)",r[0] in(201,400),"%s %s %s"%(r[0],err(r[2]),(r[2] or {}).get("data",{}).get("code")))
    else: bad("XC-07 %s"%nm,r,(400,"INVALID_REQUEST"),n0)
# ---- XC-08/09
bad("XC-08 {}",post({}),(400,"VALIDATION_ERROR"),n0)
r=post({"name":"n"}); bad("XC-09 missing code",r,(400,"VALIDATION_ERROR"),n0,"  details=%s"%json.dumps((r[2] or {}).get("error",{}).get("details")))
r=post({"code":uc()}); bad("XC-09 missing name",r,(400,"VALIDATION_ERROR"),n0,"  details=%s"%json.dumps((r[2] or {}).get("error",{}).get("details")))
bad("XC-09 code null",post({"code":None,"name":"n"}),(400,"VALIDATION_ERROR"),n0)
bad("XC-09 name null",post({"code":uc(),"name":None}),(400,"VALIDATION_ERROR"),n0)
r=post({"code":"ab","name":""}); det=(r[2] or {}).get("error",{}).get("details")
rec("XC-09 details names fields, no value echo",r[0]==400 and "code" in json.dumps(det) and "name" in json.dumps(det) and '"ab"' not in r[3],"%s"%json.dumps(det)[:200])
# ---- XC-34 types
for nm,b in [("code int",{"code":123,"name":"n"}),("code float",{"code":1.5,"name":"n"}),("code bool",{"code":True,"name":"n"}),("code array",{"code":["ABCD"],"name":"n"}),("code obj",{"code":{"a":1},"name":"n"}),("name array",{"code":uc(),"name":["x"]}),("name int",{"code":uc(),"name":5}),("name obj",{"code":uc(),"name":{}}),("name bool",{"code":uc(),"name":False}),("desc obj",{"code":uc(),"name":"n","description":{}}),("desc int",{"code":uc(),"name":"n","description":7}),("desc array",{"code":uc(),"name":"n","description":["a"]}),("desc bool",{"code":uc(),"name":"n","description":True})]:
    bad("XC-34 %s"%nm,post(b),(400,"VALIDATION_ERROR"),n0)
# ---- XC-18/19 unsupported
for f,v in [("isSystem",True),("isSystem",False),("isAssignable",False),("isAssignable",True),("permissions",["role:read"]),("permissions",[]),("id",str(uuid.uuid4())),("createdAt","2020-01-01T00:00:00Z"),("updatedAt","2020-01-01T00:00:00Z"),("deletedAt",None),("version",1),("foo","bar"),("Code","X"),("is_system",True),("extra",{"a":1})]:
    r=post({"code":uc(),"name":"n",f:v}); bad("XC-18/19 field %s=%s"%(f,v),r,(400,"UNSUPPORTED_FIELD"),n0,"  details=%s"%json.dumps((r[2] or {}).get("error",{}).get("details")))
r=post({"foo":1}); rec("QA-06 unsupported precedence over validation ({foo})",(r[0],err(r[2])) in[(400,"UNSUPPORTED_FIELD"),(400,"VALIDATION_ERROR")],"%s %s"%(r[0],err(r[2])))
r=post({"code":"ab","name":"","isSystem":True}); rec("QA-06 unsupported+invalid at once",r[0]==400,"%s %s"%(r[0],err(r[2])))
# ---- 409
c=uc("DUP"); r1=post({"code":c,"name":"n"}); e1=ev_n(); n1=roles_n()
r=post({"code":c,"name":"other"}); rec("XC-15 same code 409 no row/audit",(r[0],err(r[2]))==(409,"ROLE_CODE_ALREADY_EXISTS") and roles_n()==n1 and ev_n()==e1 and c not in r[3],"%s %s"%(r[0],err(r[2])))
print("409-BODY",r[3][:300])
for nm,cc in [("lower",c.lower()),("mixed",c.title()),("padded"," %s "%c.lower())]:
    r=post({"code":cc,"name":"n"}); rec("XC-15 %s 409"%nm,(r[0],err(r[2]))==(409,"ROLE_CODE_ALREADY_EXISTS") and roles_n()==n1 and ev_n()==e1,"%s %s"%(r[0],err(r[2])))
# soft-deleted XC-16
c=uc("SOFT"); r1=post({"code":c,"name":"n"}); sql("update identity.roles set deleted_at=now() where id='%s'"%r1[2]["data"]["id"])
n1=roles_n(); e1=ev_n()
for nm,cc in [("same",c),("lower",c.lower())]:
    r=post({"code":cc,"name":"n"}); rec("XC-16 soft-deleted %s -> 409"%nm,(r[0],err(r[2]))==(409,"ROLE_CODE_ALREADY_EXISTS") and roles_n()==n1 and ev_n()==e1,"%s %s"%(r[0],err(r[2])))
# soft-deleted system role
sql("update identity.roles set deleted_at=now() where code='CUSTOMER'"); r=post({"code":"customer","name":"n"}); rec("XC-16 soft-deleted SYSTEM role CUSTOMER -> 409",(r[0],err(r[2]))==(409,"ROLE_CODE_ALREADY_EXISTS"),"%s %s"%(r[0],err(r[2]))); sql("update identity.roles set deleted_at=null where code='CUSTOMER'")
# XC-17
for cc in ["ADMIN","admin","staff","Customer","STAFF","CUSTOMER","  admin  "]:
    r=post({"code":cc,"name":"n"}); rec("XC-17 system code %r -> 409"%cc,(r[0],err(r[2]))==(409,"ROLE_CODE_ALREADY_EXISTS"),"%s %s"%(r[0],err(r[2])))
print("SYSTEM-ROLES",sql("select string_agg(code||':'||is_system::text||':'||coalesce(deleted_at::text,'-'),',' order by code) from identity.roles where is_system"))
# 409 must not precede validation: dup + invalid name
r=post({"code":"ADMIN","name":""}); rec("QA-07 validation before 409 (ADMIN + empty name)",(r[0],err(r[2]))==(400,"VALIDATION_ERROR"),"%s %s"%(r[0],err(r[2])))
# ---- XC-02..06 authn/authz
n0=roles_n(); e0=ev_n()
DBP=lambda code: json.loads(sql("select json_agg(p.code order by p.code) from identity.role_permissions rp join identity.roles r on r.id=rp.role_id join identity.permissions p on p.id=rp.permission_id where r.code='%s' and rp.deleted_at is null"%code))
DBADMIN=jwt(DBP("ADMIN"),["ADMIN"]); DBSTAFF=jwt(DBP("STAFF"),["STAFF"]); DBCUST=jwt(DBP("CUSTOMER"),["CUSTOMER"])
V=lambda: {"code":uc("AUTH"),"name":"n"}
for nm,tk,ex in [("XC-02 only role:read (CUSTOMER role)",ONLYREAD,(403,"FORBIDDEN")),("XC-02 ADMIN token w/o role:manage (old)",jwt([p for p in ADMIN_PERMS if p!="role:manage"],["ADMIN"]),(403,"FORBIDDEN")),("XC-02 perms empty",jwt([],["ADMIN"]),(403,"FORBIDDEN")),("XC-02 ROLE:MANAGE case",jwt(["ROLE:MANAGE"],["ADMIN"]),(403,"FORBIDDEN")),("XC-02 role:manage2",jwt(["role:manage2"],["ADMIN"]),(403,"FORBIDDEN")),("XC-02 role:*",jwt(["role:*"],["ADMIN"]),(403,"FORBIDDEN")),("XC-02 user:update only",jwt(["user:update","user:delete","role:read"],["ADMIN"]),(403,"FORBIDDEN")),("XC-03 STAFF (DB perms)",DBSTAFF,(403,"FORBIDDEN")),("XC-04 CUSTOMER (DB perms)",DBCUST,(403,"FORBIDDEN"))]:
    r=post(V(),tok=tk); rec(nm,(r[0],err(r[2]))==ex and roles_n()==n0 and ev_n()==e0,"%s %s"%(r[0],err(r[2])))
r=post(V(),tok=""); rec("XC-05 no token",(r[0],err(r[2]))==(401,"MISSING_ACCESS_TOKEN") and roles_n()==n0,"%s %s CC=%s"%(r[0],err(r[2]),r[1].get("cache-control")))
for nm,au in [("Basic","Basic dXNlcjpwYXNz"),("Bearer empty","Bearer "),("Bearer only","Bearer"),("lowercase bearer?","bearer x")]:
    r=post(V(),tok="",auth=au); rec("XC-05 %s"%nm,r[0]==401 and roles_n()==n0,"%s %s"%(r[0],err(r[2])))
r=post(V(),tok=EXPIRED); rec("XC-06 expired",(r[0],err(r[2]))==(401,"ACCESS_TOKEN_EXPIRED"),"%s %s"%(r[0],err(r[2])))
r=post(V(),tok="garbage.token.here"); rec("XC-06 garbage",(r[0],err(r[2]))==(401,"INVALID_ACCESS_TOKEN"),"%s %s"%(r[0],err(r[2])))
r=post(V(),tok=jwt(ADMIN_PERMS,["ADMIN"],secret=b"wrong-secret-wrong-secret-wrong-secret-xx")); rec("XC-06 bad signature",(r[0],err(r[2]))==(401,"INVALID_ACCESS_TOKEN"),"%s %s"%(r[0],err(r[2])))
r=post(V(),tok=secrets.token_urlsafe(32)); rec("XC-06 refresh-like opaque string",(r[0],err(r[2]))==(401,"UNSUPPORTED_TOKEN_TYPE"),"%s %s"%(r[0],err(r[2])))
r=post(V(),tok=jwt(ADMIN_PERMS,["ADMIN"],iss="evil")); r2=post(V(),tok=jwt(None,["ADMIN"])); rec("XC-06 token w/o perms claim -> UNSUPPORTED_TOKEN_TYPE",(r2[0],err(r2[2]))==(401,"UNSUPPORTED_TOKEN_TYPE"),"%s %s"%(r2[0],err(r2[2])))
rec("XC-06 wrong issuer",r[0]==401,"%s %s"%(r[0],err(r[2])))
tt=jwt(ADMIN_PERMS,["ADMIN"]); h,p,s_=tt.split("."); r=post(V(),tok=h+"."+p+"."); rec("XC-06 alg-none-like/empty sig",r[0]==401,"%s %s"%(r[0],err(r[2])))
rec("XC-06 no rows written by all denied",roles_n()==n0 and ev_n()==e0,"")
# 401/403 precede body validation
r=post("{broken",tok="",ctype="application/json"); rec("XC-28 401 before body parse",(r[0],err(r[2]))==(401,"MISSING_ACCESS_TOKEN"),"%s %s"%(r[0],err(r[2])))
r=post("{broken",tok=DBSTAFF,ctype="application/json"); rec("XC-28 403 before body parse",(r[0],err(r[2]))==(403,"FORBIDDEN"),"%s %s"%(r[0],err(r[2])))
r=post({"code":"ADMIN","name":"n","isSystem":True},tok=DBSTAFF); rec("XC-28 403 before unsupported/409",(r[0],err(r[2]))==(403,"FORBIDDEN"),"%s %s"%(r[0],err(r[2])))
# ---- XC-27 header
for nm,hv,tk in [("missing + admin",False,ADMIN),("missing + no token",False,""),("missing + garbage token",False,"garbage"),("empty",   "",ADMIN),("bad format","abc",ADMIN),("bad format STAFF","abc",DBSTAFF),("too long","a"*300,ADMIN),("space","a b",ADMIN)]:
    r=call(P,"POST",tok=tk,hdr=hv,body=V()); rec("XC-27 %s"%nm,(r[0],err(r[2]))==(400,"CLIENT_MESSAGE_ID_INVALID") and roles_n()==n0,"%s %s CC=%s"%(r[0],err(r[2]),r[1].get("cache-control")))
# ---- XC-29 405
for m in ["PUT","PATCH","DELETE"]:
    for nm,tk,ex in [("none","",401),("staff",DBSTAFF,403),("admin",ADMIN,405)]:
        r=call(P,m,tok=tk,body={"code":"ABCDE","name":"n"} if m!="DELETE" else None); al=set(a.strip() for a in (r[1].get("allow") or "").split(",") if a.strip())
        rec("XC-29 %s %s"%(m,nm),r[0]==ex and (ex!=405 or (al=={"GET","POST"} and err(r[2])=="METHOD_NOT_ALLOWED" and nostore(r[1]))),"%s %s allow=%s"%(r[0],err(r[2]),r[1].get("allow")))
r=call(P,"PUT",tok=MANAGEONLY,body={}); rec("XC-29 PUT w/ only role:manage (note: ADR/dev: 403)",r[0] in(403,405),"%s %s"%(r[0],err(r[2])))
for m in ["HEAD","OPTIONS","TRACE"]:
    r=call(P,m,tok=ADMIN); rec("QA-08 %s /roles (record)"%m,True,"%s allow=%s"%(r[0],r[1].get("allow")))
# ---- XC-30 content-type
for nm,ct,b in [("text/plain","text/plain",'{"code":"%s","name":"n"}'),("form","application/x-www-form-urlencoded","code=%s&name=n"),("xml","application/xml","<a/>"),("no ctype",None,'{"code":"%s","name":"n"}'),("json charset","application/json; charset=utf-8",'{"code":"%s","name":"n"}')]:
    cc=uc("CT"); bb=b%cc if "%s" in b else b
    r=call(P,"POST",body=bb,ctype=ct) if ct else call(P,"POST",body=bb)
    created=roles_n("code='%s'"%cc)
    ok=(created==1 and r[0]==201) if "charset" in nm else (r[0] in(400,415) and created==0)
    rec("XC-30 content-type %s"%nm,ok,"%s %s created=%s"%(r[0],err(r[2]),created))
# ---- QA-01 permission only, no ADMIN role
r=post(V(),tok=MANAGEONLY); rec("QA-09 role:manage w/o ADMIN role -> 201 (permission-only)",r[0]==201,"%s"%r[0])
r=post(V(),tok=jwt(["role:manage"],["CUSTOMER"])); rec("QA-09b role:manage as CUSTOMER role -> 201",r[0]==201,"%s"%r[0])
r=post(V(),tok=jwt(ADMIN_PERMS,["CUSTOMER"])); rec("QA-09c ADMIN perms but roles=[CUSTOMER] -> 201",r[0]==201,"%s"%r[0])
# token claims variations
r=post(V(),tok=jwt(["role:manage"],[])); rec("QA-10 empty roles claim",r[0] in(201,401,403),"%s %s"%(r[0],err(r[2])))
# ---- XC-33 GET regression
r=call(tok=DBADMIN); rec("XC-33 GET 200 ADMIN",r[0]==200 and nostore(r[1]),"%s n=%s"%(r[0],len(r[2]["data"])))
r=call(tok=jwt(["role:manage"],["ADMIN"])); rec("XC-33 GET with role:manage only -> 403",(r[0],err(r[2]))==(403,"FORBIDDEN"),"%s %s"%(r[0],err(r[2])))
r=call(tok=ONLYREAD); rec("XC-33 GET with role:read only 200",r[0]==200,"%s"%r[0])
r=call(tok=DBSTAFF); rec("XC-33 GET STAFF 403",r[0]==403,"%s"%r[0])
r=call(tok=""); rec("XC-33 GET none 401",r[0]==401,"%s"%r[0])
rid=sql("select id from identity.roles where code='ADMIN'")
for pth in ["/api/v1/roles/"+rid,"/api/v1/roles/ADMIN","/api/v1/roles/","/api/v1/roles/"+rid+"/permissions"]:
    for m in ["GET","POST","PUT","PATCH","DELETE"]:
        r=call(pth,m,tok=ADMIN,body={} if m!="GET" and m!="DELETE" else None); rec("XC-33 %s %s blocked (401/403/404, not 2xx/405)"%(m,pth.replace(rid,"{id}")),r[0] in(401,403,404),"%s %s"%(r[0],err(r[2])))
# total-state
print("ROLES-FINAL",sql("select count(*) from identity.roles"))
print("\nSUMMARY",sum(1 for r in RES if r[1]),"pass",sum(1 for r in RES if not r[1]),"fail")
