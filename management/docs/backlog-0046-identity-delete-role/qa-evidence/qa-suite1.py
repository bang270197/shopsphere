import os
exec(open(os.environ["H"]).read())
import re
# XRD-01/02 + 17
i,c=newrole(2); rp0=rp(i); permsb=sql("select md5(string_agg(id::text||code,',' order by id)) from identity.permissions")
otherb=sql(f"select md5(string_agg(role_id::text||permission_id::text||coalesce(deleted_at::text,'N'),',' order by id)) from identity.role_permissions where role_id<>'{i}'")
# one pre-soft-deleted rp row
extra=sql("select id from identity.permissions order by code desc limit 1")
sql(f"insert into identity.role_permissions(role_id,permission_id,deleted_at) values('{i}','{extra}','2020-01-01T00:00:00Z')"); rp0=rp(i)
sql(f"update identity.roles set updated_at='2020-05-05' where id='{i}'")
b=dbrole(i).split("|"); e0=ev()
r=dele(i); logreq("XRD-01","DELETE","/roles/"+i,r); d=r[2]["data"] if r[2] else {}
a=dbrole(i).split("|")
iso=sql(f"select to_char(deleted_at at time zone 'UTC','YYYY-MM-DD\"T\"HH24:MI:SS.MS\"Z\"') from identity.roles where id='{i}'")
ok=r[0]==200 and sorted(d.keys())==["deleted","deletedAt","id"] and d["deleted"] is True and d["id"]==i and r[1].get("Cache-Control")=="no-store" and a[0]=="t" and int(a[1])==int(b[1])+1 and a[2]==a[3] and a[2]!=b[2]
rec("XRD-01",ok,f"200 keys={sorted(d.keys())} CC={r[1].get('Cache-Control')} version {b[1]}->{a[1]} updated_at==deleted_at={a[2]==a[3]} body.deletedAt={d.get('deletedAt')} db={iso} ({a[3]})")
rec("XRD-01 deletedAt matches DB",d.get("deletedAt")==iso or (d.get("deletedAt") and d["deletedAt"][:19]==iso[:19]),f"{d.get('deletedAt')} vs {iso}")
rp1=rp(i); rows=rp1.split(",")
rows0=dict(x.rsplit(":",1) if False else (x[:36],x[37:]) for x in rp0.split(","))
rows1=dict((x[:36],x[37:]) for x in rp1.split(","))
pre=[k for k,v in rows0.items() if v!="N"]; act=[k for k,v in rows0.items() if v=="N"]
ok=len(rows0)==len(rows1) and all(rows1[k]==rows0[k] for k in pre) and all(rows1[k]!="N" for k in act) and len(act)==2
rec("XRD-02",ok and sql("select md5(string_agg(id::text||code,',' order by id)) from identity.permissions")==permsb and sql(f"select md5(string_agg(role_id::text||permission_id::text||coalesce(deleted_at::text,'N'),',' order by id)) from identity.role_permissions where role_id<>'{i}'")==otherb,f"rows before {len(rows0)} after {len(rows1)}; 2 active now soft-deleted, 1 pre-deleted kept ({rows0[pre[0]]}); permissions table & other roles' rp unchanged; rp_deleted_at={sql(f'select count(distinct deleted_at) from identity.role_permissions where role_id=\'{i}\' and deleted_at>\'2021-01-01\'')} distinct")
# XRD-17
rows=sql(f"select user_id is null,actor_user_id,result,metadata::text from identity.user_security_events where event_type='ROLE_DELETED' and metadata->>'roleId'='{i}'").split("\n")
m=json.loads(rows[0].split("|",3)[3]); f=rows[0].split("|")
ok=len(rows)==1 and f[0]=="t" and f[1]==ADMIN_ID and f[2]=="SUCCESS" and m.get("roleId")==i and m.get("roleCode")==c and m.get("roleName")=="QA "+c and m.get("isSystem") is False and m.get("deletedAt") and m.get("clientMessageId","").startswith("qa46-") and "token" not in rows[0].lower() and "secret" not in rows[0].lower()
rec("XRD-17",ok,f"1 audit; metadata keys={sorted(m.keys())}")
LOG.write("  audit: "+rows[0]+"\n")
# XRD-03
i3,_=newrole(0); chk("XRD-03",dele(i3),200)
# XRD-04
i4,_=newrole(1); base=dbrole(i4)
import itertools
for nm,t in [("STAFF",T_STAFF),("role:read only",T_READ),("CUSTOMER",tok(STAFF_ID,["CUSTOMER"],["product:read","order:create","order:read_own"]))]:
    rs=[dele(i4,t),dele("abc",t),dele(str(uuid.uuid4()),t),req("DELETE","/roles/abc",t,raw="{}")]
    rec("XRD-04 "+nm,all(x[0]==403 and err(x[2])=="FORBIDDEN" for x in rs),str([(x[0],err(x[2])) for x in rs]))
rec("XRD-04 unchanged",dbrole(i4)==base and ev(i4)==0,"role unchanged")
# XRD-05
for nm,t,code in [("no token",None,"MISSING_ACCESS_TOKEN"),("expired",T_EXP,"ACCESS_TOKEN_EXPIRED"),("bad sig",T_BADSIG,"INVALID_ACCESS_TOKEN"),("garbage","abc.def.ghi","INVALID_ACCESS_TOKEN")]:
    chk("XRD-05 "+nm,req("DELETE","/roles/"+i4,t),401,code)
rr=req("DELETE","/roles/"+i4,T_ADMIN,headers={"Authorization":"Basic abc"}); rec("XRD-05 basic",rr[0]==401,f"{rr[0]} {err(rr[2])}")
# refresh-typed token
def tokt(typ):
    now=int(time.time()); h=b64(json.dumps({"alg":"HS256","typ":typ}).encode()); p=b64(json.dumps({"sub":ADMIN_ID,"iss":"shopsphere","aud":["shopsphere-api"],"iat":now,"exp":now+900,"jti":"x","roles":["ADMIN"],"perms":APERMS,"token_type":"refresh","type":"refresh"}).encode())
    return h+"."+p+"."+b64(hmac.new(SECRET,(h+"."+p).encode(),hashlib.sha256).digest())
rr=req("DELETE","/roles/"+i4,tokt("refresh")); rec("XRD-05 refresh-like",rr[0]==401,f"{rr[0]} {err(rr[2])} (informational)")
# XRD-06
for bad in ["abc","1234","00000000-0000-0000-0000-00000000000","zzzzzzzz-zzzz-zzzz-zzzz-zzzzzzzzzzzz"]:
    r=dele(bad); chk("XRD-06 id="+bad,r,400,"INVALID_UUID","msg="+str(r[2]["error"]["message"]) if r[2] else "")
# XRD-07
i7,_=newrole(1); base=dbrole(i7); e0=ev()
for nm,raw in [("{}","{}"),('{"a":1}','{"a":1}'),("x","x"),("space"," "),("null","null"),("[]","[]")]:
    r=req("DELETE","/roles/"+i7,T_ADMIN,raw=raw); logreq("XRD-07 "+nm,"DELETE","/roles/"+i7,r); chk("XRD-07 body "+nm,r,400,"INVALID_REQUEST","msg="+str(r[2]["error"]["message"]) if r[2] else "")
# body without content-type
rec("XRD-07 state",dbrole(i7)==base and ev()==e0,"role unchanged, no audit")
# raw socket content-length 0
def rawdel(i,extra=""):
    s=socket.create_connection(("localhost",18091)); msg=f"DELETE /api/v1/roles/{i} HTTP/1.1\r\nHost: localhost\r\nAuthorization: Bearer {T_ADMIN}\r\nX-Client-Message-Id: {cid()}\r\n{extra}\r\nConnection: close\r\n\r\n"
    s.sendall(msg.encode()); d=b""
    while True:
        x=s.recv(4096)
        if not x: break
        d+=x
    return d.decode(errors="replace")
resp=rawdel(i7,"Content-Length: 0\r\n").split("\r\n")[0]; LOG.write("  [XRD-07 CL0] "+resp+"\n")
rec("XRD-07 Content-Length:0 valid",resp.startswith("HTTP/1.1 200"),resp)
i7b,_=newrole(0); rr=req("DELETE","/roles/"+i7b,T_ADMIN); rec("XRD-07 no body valid",rr[0]==200,str(rr[0]))
# XRD-08/09
chk("XRD-08",dele(str(uuid.uuid4())),404,"ROLE_NOT_FOUND")
m8=dele(str(uuid.uuid4()))[2]["error"]["message"]
e0=ev(); vb=dbrole(i)
r=dele(i); chk("XRD-09",r,404,"ROLE_NOT_FOUND"); rec("XRD-09 same message/no audit/version",r[2]["error"]["message"]==m8 and ev()==e0 and dbrole(i)==vb,f"msg same={r[2]['error']['message']==m8}")
# XRD-10
ids={r:sql(f"select id from identity.roles where code='{r}'") for r in ["ADMIN","STAFF","CUSTOMER"]}
sb=sql("select md5(string_agg(code||version||updated_at||coalesce(deleted_at::text,'N'),',' order by code)) from identity.roles where is_system")
rpb=sql("select md5(string_agg(id::text||coalesce(deleted_at::text,'N'),',' order by id)) from identity.role_permissions"); e0=ev()
for k,v in ids.items(): chk("XRD-10 "+k+" (no users)",dele(v),403,"SYSTEM_ROLE_DELETION_NOT_ALLOWED")
u=mkuser("qasys"); assign(ids["STAFF"],u); chk("XRD-10 STAFF w/ user",dele(ids["STAFF"]),403,"SYSTEM_ROLE_DELETION_NOT_ALLOWED")
sql(f"update identity.user_roles set deleted_at=now() where user_id='{u}'"); chk("XRD-10 STAFF after cleanup",dele(ids["STAFF"]),403,"SYSTEM_ROLE_DELETION_NOT_ALLOWED")
rec("XRD-10 nothing changed",sb==sql("select md5(string_agg(code||version||updated_at||coalesce(deleted_at::text,'N'),',' order by code)) from identity.roles where is_system") and rpb==sql("select md5(string_agg(id::text||coalesce(deleted_at::text,'N'),',' order by id)) from identity.role_permissions") and ev()==e0,"system roles, role_permissions, audit unchanged")
# XRD-11..16
i11,_=newrole(2); u1=mkuser("qau"); assign(i11,u1); b=(dbrole(i11),rp(i11),ur(i11)); e0=ev()
r=dele(i11); chk("XRD-11 ACTIVE",r,409,"ROLE_IN_USE","msg="+str(r[2]["error"]["message"])); logreq("XRD-11","DELETE","/roles/"+i11,r)
rec("XRD-11 unchanged",b==(dbrole(i11),rp(i11),ur(i11)) and ev()==e0,"role, rp, ur, audit unchanged")
for st in ["LOCKED","DISABLED"]:
    ii,_=newrole(1); assign(ii,mkuser("qa"+st.lower(),st)); chk("XRD-12 "+st,dele(ii),409,"ROLE_IN_USE")
ii,_=newrole(1); uu=mkuser("qadel",deleted=True); assign(ii,uu); b=ur(ii); chk("XRD-13 soft-deleted user only",dele(ii),200); rec("XRD-13 user_roles intact",ur(ii)==b and b,"user_roles unchanged: "+str(b))
ii,_=newrole(1); assign(ii,mkuser("qalive"),deleted=True); chk("XRD-14 soft-deleted user_roles",dele(ii),200)
ii,_=newrole(1); assign(ii,mkuser("qalive")); assign(ii,mkuser("qadel2",deleted=True)); chk("XRD-15 live+deleted user",dele(ii),409,"ROLE_IN_USE")
rec("XRD-16 user not losing role",sql(f"select count(*) from identity.user_roles where role_id='{i11}' and deleted_at is null")=="1","user_roles active count still 1")
# XRD-32
ii,_=newrole(1); us=[mkuser("qam") for _ in range(5)]
for x in us: assign(ii,x)
chk("XRD-32 pre",dele(ii),409,"ROLE_IN_USE")
sql(f"update identity.user_roles set deleted_at=now() where role_id='{ii}'"); chk("XRD-32 after soft-revoke",dele(ii),200)
ii,_=newrole(1)
for x in us: assign(ii,x)
sql(f"delete from identity.user_roles where role_id='{ii}'"); chk("XRD-32 after hard removal",dele(ii),200)
# XRD-18
rec("XRD-18",ev()==int(sql("select count(*) from identity.user_security_events where event_type='ROLE_DELETED'")) and ev(i11)==0 and ev(ids["ADMIN"])==0,"no audit for failed ones (i11, system roles)")
# XRD-19
il,cl=newrole(1); chk("XRD-19 del",dele(il),200)
g=req("GET","/roles",T_ADMIN); lst=json.dumps(g[2]); rec("XRD-19",g[0]==200 and il not in lst and cl not in lst and "deletedAt" not in lst and '"version"' not in lst,f"GET /roles {g[0]}; deleted role absent; no deletedAt/version")
# XRD-20
chk("XRD-20 same code",req("POST","/roles",T_ADMIN,{"code":cl,"name":"n"}),409,"ROLE_CODE_ALREADY_EXISTS")
chk("XRD-20 lower",req("POST","/roles",T_ADMIN,{"code":cl.lower(),"name":"n"}),409,"ROLE_CODE_ALREADY_EXISTS")
rec("XRD-20 row kept",sql(f"select code from identity.roles where id='{il}'")==cl and sql(f"select count(*) from identity.roles where upper(code)='{cl}'")=="1","old row kept with code intact, only 1 row")
# XRD-21
chk("XRD-21 PATCH",req("PATCH","/roles/"+il,T_ADMIN,{"name":"zz"}),404,"ROLE_NOT_FOUND")
for m,p in [("POST","/roles/"+il+"/restore"),("PUT","/roles/"+il+"/restore"),("PATCH","/roles/"+il+"/restore")]:
    r=req(m,p,T_ADMIN); rec("XRD-21 "+m+" restore (denyAll multi-segment: 401 accepted, see report)",r[0] in (401,404,405),f"{r[0]} {err(r[2])}")
# XRD-27
i27,_=newrole(0)
for m in ["GET","POST","PUT"]:
    r=req(m,"/roles/"+i27,T_ADMIN,{"a":1} if m!="GET" else None); rec("XRD-27 "+m+" /roles/{id}",r[0]==405 and sorted((r[1].get("Allow") or "").split(", "))==["DELETE","PATCH"],f"{r[0]} Allow={r[1].get('Allow')}")
for m in ["DELETE","PATCH","PUT"]:
    r=req(m,"/roles",T_ADMIN,{"a":1} if m!="DELETE" else None); rec("XRD-27 "+m+" /roles",r[0]==405 and r[1].get("Allow")=="GET, POST",f"{r[0]} Allow={r[1].get('Allow')}")
r=req("GET","/roles/"+i27,None); rec("XRD-27 GET no token",r[0]==401,str(r[0]))
r=req("GET","/roles/"+i27,T_STAFF); rec("XRD-27 GET STAFF",r[0]==403,str(r[0]))
r=req("GET","/roles/"+i27,T_READ); rec("XRD-27 GET role:read",r[0]==405,str(r[0]))
for p in ["/roles/"+i27+"/x","/roles/"+i27+"/x/y","/roles/a/b/c"]:
    r=req("DELETE",p,T_ADMIN); rec("XRD-27 DELETE "+p[-12:],r[0] in (401,403,404) and r[0]!=405,f"{r[0]} {err(r[2])}")
    r=req("DELETE",p,None); rec("XRD-27 DELETE noauth "+p[-12:],r[0]==401 or r[0]==403,f"{r[0]}")
# XRD-28
for nm,h in [("missing",None),("bad","x"),("empty",""),("too long","a"*200),("bad chars","a b!")]:
    for t,tn in [(None,"no token"),(T_ADMIN,"admin")]:
        r=req("DELETE","/roles/"+i27,t,mid=False,headers={"X-Client-Message-Id":h} if h is not None else None); chk(f"XRD-28 {nm} {tn}",r,400,"CLIENT_MESSAGE_ID_INVALID")
chk("XRD-27 role i27 survived",dele(i27),200)
# XRD-29 statement counting
LOGF=sql("select 1")
def stmts(): return int(sql("select 0")) 
