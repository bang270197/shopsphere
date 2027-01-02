import os
exec(open(os.environ["S"]+"/qa.py").read())
FW=sql("select schemaname||'.'||tablename from pg_tables where tablename like 'flyway%'")
print("flyway:",sql(f"select version||':'||success from {FW} order by installed_rank"))
FWV=sql(f"select string_agg(version||':'||success,',' order by installed_rank) from {FW}")
# XRU-26
cols=sql("select column_name||' '||is_nullable||' '||column_default from information_schema.columns where table_schema='identity' and table_name='roles' and column_name='version'")
rec("XRU-26",("NO" in cols and "0" in cols and "8:true" in FWV and all(v==0 for v in [int(x) for x in sql("select version from identity.roles").split()])),f"flyway={FWV}; col={cols}; system role versions={sql('select string_agg(code||version::text,\',\') from identity.roles where is_system')}")
# XRU-01
i,c=newrole(); before=dbrole(i).split("|")
r=patch(i,{"name":"  New  Name ","description":"New desc","isAssignable":False}); logreq("XRU-01","PATCH","/roles/"+i,r)
d=r[2]["data"] if r[2] else {}
after=dbrole(i).split("|")
ok=r[0]==200 and sorted(d.keys())==sorted(["id","code","name","description","isSystem","isAssignable","createdAt","updatedAt"]) and d["name"]=="New  Name" and d["code"]==c and d["isSystem"] is False and d["isAssignable"] is False and r[1].get("Cache-Control")=="no-store" and after[3]=="1" and after[4]!=before[4] and "version" not in r[3].decode() and "deletedAt" not in r[3].decode()
rec("XRU-01",ok,f"200 keys={sorted(d.keys())} name={d.get('name')!r} db version {before[3]}->{after[3]} updated_at changed={after[4]!=before[4]}")
# XRU-02
i,c=newrole()
r=patch(i,{"name":"Only Name"}); a=dbrole(i).split("|")
ok1=r[0]==200 and a[0]=="Only Name" and a[1]=="desc" and a[2]=="t"
r=patch(i,{"description":"Only Desc"}); a=dbrole(i).split("|"); ok2=r[0]==200 and a[0]=="Only Name" and a[1]=="Only Desc" and a[2]=="t"
r=patch(i,{"isAssignable":False}); a=dbrole(i).split("|"); ok3=r[0]==200 and a[0]=="Only Name" and a[1]=="Only Desc" and a[2]=="f" and a[3]=="3"
rec("XRU-02",ok1 and ok2 and ok3,f"single-field updates {ok1},{ok2},{ok3}; final {a}")
# XRU-03
i,c=newrole(); base=dbrole(i)
for nm,t in [("role:read-only",T_READ),("STAFF",T_STAFF)]:
    rs=[patch(i,{"name":"x"},t),patch("abc",{"bad":1},t),patch(str(uuid.uuid4()),{"name":"x"},t),patch(i,None,t)]
    chk("XRU-03 "+nm,rs[0],403,"FORBIDDEN"); rec("XRU-03 "+nm+" ordering",all(x[0]==403 and err(x[2])=="FORBIDDEN" for x in rs),"403 before 400 id/404/body: "+str([x[0] for x in rs]))
rec("XRU-03 unchanged",dbrole(i)==base,"role unchanged after forbidden calls")
# CUSTOMER token
chk("XRU-03 CUSTOMER",patch(i,{"name":"x"},tok(STAFF_ID,["CUSTOMER"],["product:read","order:create","order:read_own"])),403,"FORBIDDEN")
# XRU-04
for nm,t,code in [("no token",None,"MISSING_ACCESS_TOKEN"),("expired",T_EXP,"ACCESS_TOKEN_EXPIRED"),("bad sig",T_BADSIG,"INVALID_ACCESS_TOKEN"),("garbage","abc.def.ghi","INVALID_ACCESS_TOKEN")]:
    r=req("PATCH","/roles/"+i,t,{"name":"x"}); chk("XRU-04 "+nm,r,401,code)
r=req("PATCH","/roles/"+i,T_ADMIN,{"name":"x"},headers={"Authorization":"Basic abc"}); rec("XRU-04 basic scheme",r[0]==401,f"{r[0]} {err(r[2])}")
# UNSUPPORTED_TOKEN_TYPE: typ header variants (refresh-like)
# XRU-05
for bad in ["abc","1234","00000000-0000-0000-0000-00000000000","zzzzzzzz-zzzz-zzzz-zzzz-zzzzzzzzzzzz"]:
    r=patch(bad,{"bogus":1}); chk("XRU-05 id="+bad,r,400,"INVALID_UUID",("msg="+r[2]["error"]["message"]) if r[2] else "")
# XRU-06
chk("XRU-06 unknown id",patch(str(uuid.uuid4()),{"name":"x"}),404,"ROLE_NOT_FOUND")
i,c=newrole(); sql(f"update identity.roles set deleted_at=now() where id='{i}'")
chk("XRU-06 soft-deleted",patch(i,{"name":"x"}),404,"ROLE_NOT_FOUND")
# XRU-07
ids={r:sql(f"select id from identity.roles where code='{r}'") for r in ["ADMIN","STAFF","CUSTOMER"]}
b0=sql("select string_agg(code||name||coalesce(description,'')||version||updated_at,',' order by code) from identity.roles where is_system")
e0=sql("select count(*) from identity.user_security_events")
for k,v in ids.items(): chk("XRU-07 "+k,patch(v,{"name":"Hack"}),403,"SYSTEM_ROLE_MODIFICATION_NOT_ALLOWED")
chk("XRU-07 ADMIN no-op body",patch(ids["ADMIN"],{"isAssignable":True}),403,"SYSTEM_ROLE_MODIFICATION_NOT_ALLOWED")
b1=sql("select string_agg(code||name||coalesce(description,'')||version||updated_at,',' order by code) from identity.roles where is_system")
rec("XRU-07 no data/audit change",b0==b1 and e0==sql("select count(*) from identity.user_security_events"),"system roles and events unchanged")
# XRU-08
i,c=newrole(); base=dbrole(i)
cases=[("no body",dict(body=None)),("malformed","{bad"),("array","[1]"),("string",'"x"'),("null","null"),("dup key",'{"name":"a","name":"b"}'),("{}","{}"),("empty","")]
for nm,raw in cases:
    r=req("PATCH","/roles/"+i,T_ADMIN,raw=raw) if isinstance(raw,str) else req("PATCH","/roles/"+i,T_ADMIN)
    logreq("XRU-08 "+nm,"PATCH","/roles/"+i,r); chk("XRU-08 "+nm,r,400,"INVALID_REQUEST")
rec("XRU-08 unchanged",dbrole(i)==base,"no change")
# XRU-09
for f in ["code","id","isSystem","permissions","createdAt","updatedAt","deletedAt","foo","version"]:
    r=patch(i,{f:"x"}); chk("XRU-09 "+f,r,400,"UNSUPPORTED_FIELD")
r=patch(i,{"name":"","foo":1}); chk("XRU-09 lang+invalid name",r,400,"UNSUPPORTED_FIELD")
rec("XRU-09 unchanged",dbrole(i)==base,"no change")
# XRU-10
for nm,v in [("null",None),("empty",""),("blank","   "),("101",("a"*101)),("number",5),("array",["a"]),("object",{"a":1}),("bool",True)]:
    chk("XRU-10 name="+nm,patch(i,{"name":v}),400,"VALIDATION_ERROR")
r=patch(i,{"name":"b"*100}); rec("XRU-10 100 chars",r[0]==200,str(r[0]))
# XRU-11
i2,_=newrole()
r=patch(i2,{"description":None}); rec("XRU-11 null",r[0]==200 and r[2]["data"]["description"] is None and dbrole(i2).split("|")[1]=="<NULL>",f"{r[0]} desc={r[2]['data']['description'] if r[2] else None}")
for v in ["","   "]:
    i3,_=newrole(); r=patch(i3,{"description":v}); rec(f"XRU-11 {v!r}",r[0]==200 and r[2]["data"]["description"] is None,f"{r[0]}")
# XRU-12
chk("XRU-12 256",patch(i,{"description":"d"*256}),400,"VALIDATION_ERROR")
chk("XRU-12 number",patch(i,{"description":5}),400,"VALIDATION_ERROR")
chk("XRU-12 array",patch(i,{"description":[1]}),400,"VALIDATION_ERROR")
r=patch(i,{"description":"d"*255}); rec("XRU-12 255",r[0]==200,str(r[0]))
# XRU-13
for v in [None,"true",1,0,"false",[],{}]:
    chk("XRU-13 isAssignable="+json.dumps(v),patch(i,{"isAssignable":v}),400,"VALIDATION_ERROR")
# XRU-14
base=dbrole(i); applog0=os.path.getsize(os.environ["S"]+"/app.log")
allok=True; det=[]
for fld in ["name","description"]:
    for ch in ["\u0000","\u0001","\u001f","\u007f"]:
        for pos in ["mid"]:
            v="a"+ch+"b"
            r=patch(i,{fld:v}); ok=r[0]==400 and err(r[2])=="VALIDATION_ERROR"; allok&=ok
            if not ok: det.append((fld,hex(ord(ch)),r[0]))
        # raw JSON escape form for NUL at start/end
    for v in ["\u0000a","a\u0000","\u007fa","a\u007f"]:
        r=patch(i,{fld:v}); 
        det.append((fld,repr(v),r[0]))
rec("XRU-14 NUL/C0/DEL mid",allok,f"mid-string rejections all 400 VALIDATION_ERROR; edge-position results {det}")
for fld in ["name","description"]:
    r=patch(i,{fld:"tab\there\nline\rcr"}); rec("XRU-14 tab/LF/CR in "+fld,r[0]==200,str(r[0]))
applog=open(os.environ["S"]+"/app.log",errors="replace").read()
rec("XRU-14 no ERROR log",(" ERROR " not in applog[applog0:]),"ERROR lines after: "+str(applog[applog0:].count(" ERROR ")))
# XRU-15
i4,_=newrole(); r=patch(i4,{"name":"  A   B  ","description":"  x  y  "}); a=dbrole(i4).split("|")
rec("XRU-15",r[0]==200 and a[0]=="A   B" and a[1]=="x  y",f"db name={a[0]!r} desc={a[1]!r}")
# XRU-16
i5,_=newrole(); patch(i5,{"name":"Same","description":"SD","isAssignable":True}); a0=dbrole(i5); e0=events(i5)
r=patch(i5,{"name":" Same ","description":"SD ","isAssignable":True}); a1=dbrole(i5)
rec("XRU-16",r[0]==200 and a0==a1 and events(i5)==e0 and r[2]["data"]["name"]=="Same",f"{r[0]} version {a0.split('|')[3]}->{a1.split('|')[3]} updated_at same={a0==a1} events {e0}->{events(i5)}")
# XRU-17
i6,c6=newrole(); patch(i6,{"name":"Changed","isAssignable":False})
ev=sql(f"select actor_user_id||'|'||result||'|'||coalesce(user_id::text,'NULL')||'|'||metadata::text from identity.user_security_events where event_type='ROLE_UPDATED' and metadata->>'roleId'='{i6}'")
m=json.loads(ev.split("|",3)[3]); 
rec("XRU-17",events(i6)==1 and ev.startswith(ADMIN_ID+"|SUCCESS|NULL") and sorted(m["changes"].keys())==["isAssignable","name"] and m["changes"]["name"]["newValue"]=="Changed" and "token" not in ev.lower(),f"events=1 metadata={ev.split('|',3)[3][:300]}")
# XRU-18
i7,_=newrole(); sql(f"insert into identity.user_roles(user_id,role_id) values('{TGT}','{i7}')")
patch(i7,{"isAssignable":False}); c1=sql(f"select count(*) from identity.user_roles where role_id='{i7}' and deleted_at is null")
patch(i7,{"isAssignable":True}); c2=sql(f"select count(*) from identity.user_roles where role_id='{i7}' and deleted_at is null")
i8,_=newrole(); patch(i8,{"isAssignable":False}); patch(i8,{"isAssignable":True}); c3=sql(f"select count(*) from identity.user_roles where role_id='{i8}'")
rec("XRU-18",c1=="1" and c2=="1" and c3=="0",f"user_roles after true->false={c1}, after false->true={c2}, unassigned role stays {c3}")
# XRU-19 concurrency
def race(n,rounds,same_field=True):
    stats={"200":0,"409":0,"other":[]}; lk=threading.Lock(); bad=[]
    for rd in range(rounds):
        ri,_=newrole(); v0=int(dbrole(ri).split("|")[3]); e0=events(ri)
        res=[None]*n; bar=threading.Barrier(n)
        def w(k):
            bar.wait(); res[k]=patch(ri,{"name":f"R{rd}-T{k}"} if same_field else ({"name":f"R{rd}-T{k}"} if k%2==0 else {"description":f"R{rd}-T{k}"}))
        ts=[threading.Thread(target=w,args=(k,)) for k in range(n)]
        [t.start() for t in ts]; [t.join() for t in ts]
        o200=sum(1 for x in res if x[0]==200); o409=sum(1 for x in res if x[0]==409 and err(x[2])=="ROLE_UPDATE_CONFLICT"); oth=[x[0] for x in res if x[0] not in (200,409)]
        stats["200"]+=o200; stats["409"]+=o409; stats["other"]+=oth
        a=dbrole(ri).split("|"); v1=int(a[3]); ev=events(ri)
        winnames=[res[k][2]["data"]["name"] for k in range(n) if res[k][0]==200]
        if oth or v1-v0!=ev or ev!=o200 or (same_field and a[0] not in winnames): bad.append((rd,o200,o409,oth,v0,v1,ev,a[0]))
    return stats,bad
for n,rounds,sf in [(2,10,True),(4,10,True),(8,10,True),(16,10,True),(8,10,False)]:
    s,bad=race(n,rounds,sf); rec(f"XRU-19 threads={n} rounds={rounds} {'same' if sf else 'different'}-field",not bad and not s["other"] and s["409"]>=0,f"total 200={s['200']} 409={s['409']} other={s['other']} inconsistent rounds={bad}")
# lost-update sequential check
ri,_=newrole(); res=[None]*16; bar=threading.Barrier(16)
def w2(k): bar.wait(); res[k]=patch(ri,{"name":f"L{k}"})
ts=[threading.Thread(target=w2,args=(k,)) for k in range(16)]; [t.start() for t in ts]; [t.join() for t in ts]
w200=[res[k][2]["data"]["name"] for k in range(16) if res[k][0]==200]; fin=dbrole(ri).split("|")
rec("XRU-19 no lost update",fin[0] in w200 and int(fin[3])==len(w200)==events(ri),f"winners={len(w200)} version={fin[3]} audit={events(ri)} final name={fin[0]} in winners={fin[0] in w200}")
# XRU-20 triggers
i9,_=newrole(); a0=dbrole(i9); e0=events(i9); ea=sql("select count(*) from identity.user_security_events")
sql("create or replace function identity.qa_fail() returns trigger language plpgsql as $$ begin raise exception 'qa fail'; end $$")
sql("create trigger qa_trg before insert on identity.user_security_events for each row when (new.event_type='ROLE_UPDATED') execute function identity.qa_fail()")
r=patch(i9,{"name":"TrigA"}); rec("XRU-20 audit-insert fail",r[0]==500 and r[2] and r[2].get("success") is False and dbrole(i9)==a0 and sql("select count(*) from identity.user_security_events")==ea,f"{r[0]} {err(r[2])} rolled back={dbrole(i9)==a0} body={r[3][:150]}")
sql("drop trigger qa_trg on identity.user_security_events")
sql("create trigger qa_trg2 before update on identity.roles for each row execute function identity.qa_fail()")
r=patch(i9,{"name":"TrigB"}); rec("XRU-20 role-update fail",r[0]==500 and dbrole(i9)==a0 and events(i9)==e0,f"{r[0]} {err(r[2])} rolled back={dbrole(i9)==a0}")
sql("drop trigger qa_trg2 on identity.roles"); sql("drop function identity.qa_fail()")
r=patch(i9,{"name":"TrigOK"}); rec("XRU-20 retry after drop",r[0]==200 and dbrole(i9).split("|")[3]=="1",f"{r[0]}")
# XRU-21 soft delete mid-flight
res=[];ri,_=newrole()
def sd(): time.sleep(0.02); sql(f"update identity.roles set deleted_at=now(), version=version+1 where id='{ri}'")
oks=[];
for _ in range(1):
    t=threading.Thread(target=sd); t.start()
    for k in range(30): res.append(patch(ri,{"name":f"S{k}"})[0])
    t.join()
rec("XRU-21",all(x in (200,404,409) for x in res),f"status mix during soft delete: {sorted(set(res))} counts={ {x:res.count(x) for x in set(res)} }")
# XRU-22
i,c=newrole()
for m in ["POST","PUT","DELETE","GET"]:
    r=req(m,"/roles/"+i,T_ADMIN,{"name":"x"} if m in("POST","PUT") else None); rec(f"XRU-22 {m} /roles/id",r[0]==405 and r[1].get("Allow")=="PATCH" and err(r[2])=="METHOD_NOT_ALLOWED",f"{r[0]} Allow={r[1].get('Allow')}")
for m in ["PATCH","PUT","DELETE"]:
    r=req(m,"/roles",T_ADMIN,{"name":"x"}); rec(f"XRU-22 {m} /roles",r[0]==405 and set(x.strip() for x in r[1].get("Allow","").split(","))=={"GET","POST"},f"{r[0]} Allow={r[1].get('Allow')}")
r=req("GET","/roles/"+i); rec("XRU-22 GET id no token",r[0]==401,str(r[0]))
r=req("GET","/roles/"+i,T_STAFF); rec("XRU-22 GET id STAFF",r[0]==403,str(r[0]))
r=req("PATCH","/roles/"+i+"/x",T_ADMIN,{"name":"x"}); rec("XRU-22 multi-segment",r[0] in(401,403,404) and r[0]!=405,str(r[0]))
# XRU-23
r=req("PATCH","/roles/"+i,None,{"name":"x"},mid=False); chk("XRU-23 missing header no token",r,400,"CLIENT_MESSAGE_ID_INVALID")
r=req("PATCH","/roles/"+i,T_ADMIN,{"name":"x"},mid=False,headers={"X-Client-Message-Id":"bad id!"}); chk("XRU-23 bad header",r,400,"CLIENT_MESSAGE_ID_INVALID")
# XRU-25
i,c=newrole(); patch(i,{"name":"Listed Name"})
r=req("GET","/roles",T_ADMIN); items=[x for x in r[2]["data"] if x["id"]==i]
rec("XRU-25",r[0]==200 and items and items[0]["name"]=="Listed Name" and "version" not in r[3].decode() and "deletedAt" not in r[3].decode(),f"GET /roles reflects new name; no version/deletedAt")
# XRU-27
r=patch.__call__ and req("PATCH","/users/abc",T_ADMIN,{"username":"abcd"}); rec("XRU-27",r[0]==400 and err(r[2])=="INVALID_UUID" and "người dùng" not in r[2]["error"]["message"],f"{r[0]} msg={r[2]['error']['message']}")
# XRU-30
r=req("POST","/roles",T_ADMIN,{"code":"QAFLOW"+uuid.uuid4().hex[:6].upper(),"name":"Flow","description":"d"}); nid=r[2]["data"]["id"]
rec("XRU-30 create Location",r[0]==201 and r[1].get("Location")=="/api/v1/roles/"+nid,f"{r[0]} Location={r[1].get('Location')}")
r2=patch(nid,{"name":"Flow2"}); r3=req("GET","/roles",T_ADMIN); it=[x for x in r3[2]["data"] if x["id"]==nid]
rec("XRU-30 flow",r2[0]==200 and it and it[0]["name"]=="Flow2",f"patch {r2[0]}, listed name={it[0]['name'] if it else None}")
# XRU-24 (partial, black-box) : 400/401/403 paths should not log roles queries; check via pg_stat
sql("select pg_stat_statements_reset()") 
# XRU-31 logs
applog=open(os.environ["S"]+"/app.log",errors="replace").read()
leak=[t for t in [T_ADMIN,T_STAFF,"Bearer ey"] if t in applog]
rec("XRU-31 log leak",not leak and "Exception in thread" not in applog,f"token in log={bool(leak)}; ERROR lines={applog.count(' ERROR ')}; ERROR sample={[l[:160] for l in applog.splitlines() if ' ERROR ' in l][:4]}")
# regression
r=req("GET","/roles",T_ADMIN); rec("REG GET /roles",r[0]==200 and isinstance(r[2]["data"],list) and len(r[2]["data"])>=3,f"{r[0]} n={len(r[2]['data'])}")
r=req("GET","/roles",T_STAFF); chk("REG GET /roles STAFF",r,403,"FORBIDDEN")
r=req("GET","/roles",None); chk("REG GET /roles noauth",r,401)
code="REG"+uuid.uuid4().hex[:8].upper()
r=req("POST","/roles",T_ADMIN,{"code":code.lower(),"name":"Reg","description":" d "}); chk("REG POST /roles",r,201)
r=req("POST","/roles",T_ADMIN,{"code":code,"name":"Reg"}); chk("REG POST dup code",r,409,"ROLE_CODE_ALREADY_EXISTS")
r=req("POST","/roles",T_ADMIN,{"code":"ABCD","name":"R","isSystem":True}); chk("REG POST unsupported",r,400,"UNSUPPORTED_FIELD")
r=req("POST","/roles",T_ADMIN,{}); chk("REG POST {}",r,400,"VALIDATION_ERROR")
r=req("POST","/roles",T_STAFF,{"code":"ABCDE","name":"R"}); chk("REG POST STAFF",r,403,"FORBIDDEN")
r=req("GET","/users?size=5",T_ADMIN); chk("REG GET /users",r,200)
r=req("GET","/users?size=5",T_STAFF); chk("REG GET /users STAFF",r,403)
r=req("GET","/users/"+TGT,T_ADMIN); chk("REG GET /users/id",r,200)
r=req("GET","/users/"+str(uuid.uuid4()),T_ADMIN); chk("REG GET /users/unknown",r,404,"USER_NOT_FOUND")
r=req("GET","/users/abc",T_ADMIN); chk("REG GET /users/abc",r,400,"INVALID_UUID")
r=req("PATCH","/users/"+TGT,T_ADMIN,{"username":"qatarget2"}); chk("REG PATCH /users/id",r,200)
r=req("PATCH","/users/"+TGT,T_ADMIN,{"roles":["X"]}); chk("REG PATCH user unsupported",r,400,"UNSUPPORTED_FIELD")
r=req("PATCH","/users/"+ADMIN_ID,T_ADMIN,{"status":"LOCKED"}); chk("REG PATCH self",r,403,"SELF_UPDATE_NOT_ALLOWED")
r=req("POST","/users/"+TGT,T_ADMIN,{}); rec("REG POST /users/id 405",r[0]==405 and set(x.strip() for x in r[1].get("Allow","").split(","))=={"GET","PATCH","DELETE"},f"{r[0]} Allow={r[1].get('Allow')}")
r=req("DELETE","/users/abc",T_ADMIN); chk("REG DELETE /users/abc",r,400,"INVALID_UUID")
r=req("DELETE","/users/"+str(uuid.uuid4()),T_ADMIN); chk("REG DELETE unknown",r,404,"USER_NOT_FOUND")
r=req("DELETE","/users/"+ADMIN_ID,T_ADMIN); chk("REG DELETE self",r,403,"SELF_DELETE_NOT_ALLOWED")
r=req("DELETE","/users/"+TGT,T_STAFF); chk("REG DELETE STAFF",r,403,"FORBIDDEN")
r=req("DELETE","/users/"+TGT,T_ADMIN); chk("REG DELETE user",r,200)
r=req("GET","/users/"+TGT,T_ADMIN); chk("REG GET deleted user",r,404,"USER_NOT_FOUND")
r=req("GET","/auth/me"); chk("REG /auth/me no token",r,401)
r=req("GET","/actuator/health") if False else None
n=len(R); p=sum(1 for x in R if x[1]); print(f"\nTOTAL {n} checks: {p} pass / {n-p} fail")
LOG.write(f"\nTOTAL {n} checks: {p} pass / {n-p} fail\n")
