import sys,os; sys.path.insert(0,os.path.dirname(os.path.abspath(__file__)))
from q import *
def uc(p="MC"): return p+"_"+secrets.token_hex(4).upper()
def post(b,tok=ADMIN,**kw): return call(P,"POST",tok=tok,body=b,**kw)
F=[]
def chk(n,ok):
    if not ok: F.append(n)
sub=str(uuid.uuid4()); tk=jwt(ADMIN_PERMS,["ADMIN"],sub=sub)
c=uc(); r=post({"code":c.lower(),"name":" Nm ","description":"  d "},tok=tk); d=(r[2] or {}).get("data",{})
chk("create201",r[0]==201); chk("upper",d.get("code")==c); chk("trim",d.get("name")=="Nm" and d.get("description")=="d")
chk("flags",d.get("isSystem") is False and d.get("isAssignable") is True and sql("select is_system::text||is_assignable::text from identity.roles where code='%s'"%c)=="falsetrue" if d else False)
chk("location",r[1].get("location")=="/api/v1/roles/"+d.get("id","?")); chk("keys",set(d)==K8)
chk("audit",sql("select count(*)||coalesce(max(user_id::text),'NULL')||max(actor_user_id::text) from identity.user_security_events where event_type='ROLE_CREATED' and metadata->>'roleCode'='%s'"%c)=="1NULL"+sub)
chk("dup-lower409",d2(post({"code":c.lower(),"name":"n"})) if False else (lambda x:(x[0],err(x[2])))(post({"code":c.lower(),"name":"n"}))==(409,"ROLE_CODE_ALREADY_EXISTS"))
chk("dup-no-extra-audit",sql("select count(*) from identity.user_security_events where event_type='ROLE_CREATED' and metadata->>'roleCode'='%s'"%c)=="1")
# soft-deleted
c2=uc(); r=post({"code":c2,"name":"n"}); sql("update identity.roles set deleted_at=now() where code='%s'"%c2); x=post({"code":c2.lower(),"name":"n"}); chk("softdel409",(x[0],err(x[2]))==(409,"ROLE_CODE_ALREADY_EXISTS")); chk("softdel-1row",sql("select count(*) from identity.roles where upper(code)='%s'"%c2)=="1")
chk("system409",post({"code":"admin","name":"n"})[0]==409)
# authz
chk("readonly403",post({"code":uc(),"name":"n"},tok=ONLYREAD)[0]==403); chk("manage-only-201",post({"code":uc(),"name":"n"},tok=MANAGEONLY)[0]==201)
chk("staff403",post({"code":uc(),"name":"n"},tok=STAFF)[0]==403); chk("noauth401",post({"code":uc(),"name":"n"},tok="")[0]==401)
chk("get-needs-read",call(tok=MANAGEONLY)[0]==403 and call(tok=ONLYREAD)[0]==200)
chk("405",(lambda x:(x[0],x[1].get("allow")))(call(P,"PUT",body={}))==(405,"GET, POST") or set((call(P,"PUT",body={})[1].get("allow") or "").replace(" ","").split(","))=={"GET","POST"})
# validation
for nm,b,ex in [("unsup",{"code":uc(),"name":"n","isSystem":True},"UNSUPPORTED_FIELD"),("unsup-perm",{"code":uc(),"name":"n","permissions":[]},"UNSUPPORTED_FIELD"),("len3",{"code":"ABC","name":"n"},"VALIDATION_ERROR"),("len51",{"code":"A"*51,"name":"n"},"VALIDATION_ERROR"),("name101",{"code":uc(),"name":"n"*101},"VALIDATION_ERROR"),("desc256",{"code":uc(),"name":"n","description":"d"*256},"VALIDATION_ERROR"),("emptyobj",{},"VALIDATION_ERROR"),("type",{"code":1,"name":"n"},"VALIDATION_ERROR"),("hyphen",{"code":"AB-CD","name":"n"},"VALIDATION_ERROR"),("blankname",{"code":uc(),"name":"  "},"VALIDATION_ERROR"),("sharp_s",{"code":"STRAßE","name":"n"},"VALIDATION_ERROR")]:
    x=post(b); chk("val-"+nm,(x[0],err(x[2]))==(400,ex))
chk("body-invalid",(lambda x:(x[0],err(x[2])))(post("{x",ctype="application/json"))==(400,"INVALID_REQUEST"))
x=post({"code":uc(),"name":"n","description":"   "}); chk("desc-blank-null",x[0]==201 and x[2]["data"]["description"] is None)
x=post({"code":uc(),"name":"n"*100,"description":"d"*255}); chk("max-ok",x[0]==201)
x=post({"code":"A"*4,"name":"n"}); chk("len4-ok",x[0] in(201,409))
# rollback via trigger on audit
sql("create or replace function qm_fail() returns trigger language plpgsql as $$ begin raise exception 'qm'; end $$")
sql("drop trigger if exists qm_t on identity.user_security_events"); sql("create trigger qm_t before insert on identity.user_security_events for each row when (new.event_type='ROLE_CREATED') execute function qm_fail()")
c3=uc("TR"); x=post({"code":c3,"name":"n"}); chk("rollback-500",x[0]==500); chk("rollback-norow",sql("select count(*) from identity.roles where code='%s'"%c3)=="0")
sql("drop trigger qm_t on identity.user_security_events")
# race
res=[None]*12; bar=threading.Barrier(12); rc=uc("RC")
def w(i): bar.wait(); res[i]=post({"code":(rc if i%2 else rc.lower()),"name":"r"})
ts=[threading.Thread(target=w,args=(i,)) for i in range(12)]; [t.start() for t in ts]; [t.join() for t in ts]
st=sorted(r[0] for r in res); chk("race-one201-rest409",st.count(201)==1 and st.count(409)==11); chk("race-1row-1audit",sql("select count(*) from identity.roles where upper(code)='%s'"%rc)=="1" and sql("select count(*) from identity.user_security_events where event_type='ROLE_CREATED' and metadata->>'roleCode'='%s'"%rc)=="1")
chk("index",sql("select count(*) from pg_indexes where schemaname='identity' and indexname='uq_roles_code' and indexdef ilike '%upper(%' and indexdef not ilike '%where%'")=="1")
print("RESULT","SURVIVED" if not F else "KILLED by "+",".join(F))
