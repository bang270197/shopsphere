import sys,os; sys.path.insert(0,os.path.dirname(os.path.abspath(__file__)))
from q import *
exec(open(os.path.join(os.path.dirname(os.path.abspath(__file__)),"run1.py")).read().split("base=snap()")[0].split("from q import *")[1])
dk=dict(os.environ,DOCKER_HOST="unix://"+os.path.expanduser("~/.kiri/run/docker.sock"))
def logs(since): return subprocess.run(["docker","logs","--since",since,"qa44-pgf"],capture_output=True,text=True,env=dk).stderr
sql("alter system set log_statement='all'; select pg_reload_conf();"); time.sleep(1)
base=snap()
def now(): return datetime.datetime.now(datetime.timezone.utc).strftime("%Y-%m-%dT%H:%M:%S.%f")[:-3]+"Z"
def stmts(since): return [l for l in logs(since).split("\n") if "statement:" in l or "execute " in l]
# XR-18 / XR-23
time.sleep(1); t0=now(); time.sleep(0.5)
for tk in [None,"garbage",DBSTAFF,DBCUST,OLDADMIN]: call(tok=tk or "")
for m in ["POST","DELETE"]: call(method=m,tok=DBSTAFF); call(method=m,tok="")
call(hdr=False,tok=DBADMIN)
time.sleep(0.5); ss=stmts(t0); rl=[l for l in ss if "roles" in l]
open(os.environ["QA_OUT"]+"-pgstmts-denied.txt","w").write("\n".join(l[:300] for l in ss))
rec("XR-18",len(rl)==0,"after 5 denied GETs + 4 405-denied + missing header: %d statements total, %d touch roles"%(len(ss),len(rl)))
time.sleep(0.5); t1=now(); time.sleep(0.5)
call(tok=DBADMIN); time.sleep(0.7); ss=stmts(t1)
open(os.environ["QA_OUT"]+"-pgstmts-admin-get.txt","w").write("\n".join(l[:600] for l in ss))
rl=[l for l in ss if "roles" in l]; sel=[l for l in ss if re.search(r"\bselect\b",l,re.I)]
rec("XR-23a",len(rl)==1 and not re.search(r"join|permission",rl[0],re.I) and "deleted_at is null" in rl[0].lower() and "order by" in rl[0].lower(),"1 admin GET -> %d total stmts, %d on roles: %s"%(len(ss),len(rl),rl[0][:400] if rl else ""))
# scale: 300 custom roles -> still one roles query, all returned
sql("insert into identity.roles(code,name,description,is_system,is_assignable) select 'QA_BULK_'||lpad(g::text,4,'0'),'Bulk '||g,null,false,true from generate_series(1,300) g")
t2=now(); time.sleep(0.7); s,h,j,t=call(tok=DBADMIN); time.sleep(0.7); ss=stmts(t2); rl=[l for l in ss if "roles" in l]
ex=expected()
rec("XR-23b",s==200 and len(j["data"])==303 and j["data"]==ex and len(rl)==1,"303 roles: returned %d equals-DB=%s, roles stmts=%d, total stmts=%d"%(len(j["data"]),j["data"]==ex,len(rl),len(ss)))
tm=[]; 
for i in range(10):
    a=time.time(); call(tok=DBADMIN); tm.append(time.time()-a)
print("  latency 303 roles ms:",[round(x*1000) for x in tm])
sql("delete from identity.roles where code like 'QA_BULK_%'")
rec("XR-23c cleanup",snap()==base,"restored")
# XR-09 custom role + XR-14 null description + XR-10 soft-deleted + XR-11 same created_at
ca=sql("select created_at from identity.roles where code='ADMIN'")
sql("""insert into identity.roles(code,name,description,is_system,is_assignable,created_at,updated_at) values
 ('QA_CUSTOM','Tùy chỉnh QA',null,false,false,'%s','%s'),('AAA_QA','Vai trò đầu','Mô tả',false,true,'%s','%s'),('ZZZ_QA','Vai trò cuối',null,false,true,'%s','%s'),('QA_EMPTYDESC','Empty desc','',false,true,'%s','%s')"""%((ca,)*8))
s,h,j,t=call(tok=DBADMIN); ex=expected(); cs=[x["code"] for x in j["data"]]
print("  order (same created_at):",cs)
rec("XR-09",s==200 and {"ADMIN","CUSTOMER","STAFF","QA_CUSTOM"}<=set(cs) and [x for x in j["data"] if x["code"]=="QA_CUSTOM"][0]["isSystem"] is False and [x for x in j["data"] if x["code"]=="QA_CUSTOM"][0]["isAssignable"] is False and all(x["isSystem"] for x in j["data"] if x["code"] in("ADMIN","CUSTOMER","STAFF")),"codes=%s custom isSystem=False isAssignable=False"%cs)
c=[x for x in j["data"] if x["code"]=="QA_CUSTOM"][0]; e=[x for x in j["data"] if x["code"]=="QA_EMPTYDESC"][0]
rec("XR-14",c["description"] is None and "description" in c and '"description":null' in t and e["description"]=="","null -> null (key present); '' -> ''")
rec("XR-11",cs==sorted(cs) and j["data"]==ex and cs[0]=="AAA_QA" and cs[-1]=="ZZZ_QA","same created_at -> code ASC; equals DB 'C' collation order")
# distinct created_at: custom role created later goes last; earlier first
sql("insert into identity.roles(code,name,is_system,created_at,updated_at) values('ZZ_EARLY','early',false,'2020-01-01T00:00:00Z','2020-01-01T00:00:00Z'),('AA_LATE','late',false,'2030-01-01T00:00:00Z','2030-01-01T00:00:00Z')")
s,h,j,t=call(tok=DBADMIN); cs=[x["code"] for x in j["data"]]
rec("XR-11b",cs[0]=="ZZ_EARLY" and cs[-1]=="AA_LATE" and j["data"]==expected(),"created_at ASC dominates code: first=%s last=%s"%(cs[0],cs[-1]))
# case-sensitivity of code ordering
sql("insert into identity.roles(code,name,is_system,created_at,updated_at) values('aaa_lower','lower',false,'%s','%s'),('Bbb_mixed','mixed',false,'%s','%s')"%((ca,)*4))
s,h,j,t=call(tok=DBADMIN); cs=[x["code"] for x in j["data"] if x["created_at" if False else "code"]!=None]
sub=[x for x in cs if x in ("AAA_QA","ADMIN","CUSTOMER","STAFF","ZZZ_QA","QA_CUSTOM","QA_EMPTYDESC","aaa_lower","Bbb_mixed")]
print("  mixed-case code order among same created_at:",sub, " (C-collation sorted?=%s)"%(sub==sorted(sub)))
rec("XR-11c (informational: code ordering is DB-collation)",True,"order=%s ; byte order=%s"%(sub,sub==sorted(sub)))
sql("delete from identity.roles where code in ('ZZ_EARLY','AA_LATE','aaa_lower','Bbb_mixed')")
# XR-10 soft-deleted
sql("update identity.roles set deleted_at=now() where code in ('QA_CUSTOM','CUSTOMER')")
s,h,j,t=call(tok=DBADMIN); cs=[x["code"] for x in j["data"]]
rec("XR-10",s==200 and "QA_CUSTOM" not in cs and "CUSTOMER" not in cs and "ADMIN" in cs and "STAFF" in cs and j["data"]==expected() and "deleted" not in t.lower().replace("deleted_at","") ,"soft-deleted QA_CUSTOM + system CUSTOMER absent; codes=%s"%cs)
# soft-deleted then re-created same code (partial unique): only the live one shows, with new id
# UPDATED for ADR 0030 / ticket 0044 (migration V7): a soft-deleted code is never reusable, so "soft-deleted then re-created"
# must now be REJECTED by uq_roles_code (UPPER(code), no WHERE). The live list must still exclude the soft-deleted role.
try:
    sql("insert into identity.roles(code,name,is_system) values('QA_CUSTOM','Tạo lại',false)"); rejected=False
except RuntimeError as e: rejected="uq_roles_code" in str(e)
try:
    sql("insert into identity.roles(code,name,is_system) values('qa_custom','Tạo lại',false)"); rejected2=False
except RuntimeError as e: rejected2="uq_roles_code" in str(e)
s,h,j,t=call(tok=DBADMIN); x=[r for r in j["data"] if r["code"].upper()=="QA_CUSTOM"]
rec("XR-10b (updated, ADR 0030)",rejected and rejected2 and len(x)==0,"re-creating soft-deleted code (same case and lower case) rejected by uq_roles_code=%s/%s; still absent from list=%s"%(rejected,rejected2,len(x)==0))
sql("update identity.roles set deleted_at=null where code='QA_CUSTOM'")  # un-delete (same row) so XR-10c can check updated_at is reflected
# updated_at change reflected
sql("update identity.roles set name='Đổi tên', updated_at=now() where code='QA_CUSTOM' and deleted_at is null")
s,h,j,t=call(tok=DBADMIN); x=[r for r in j["data"] if r["code"]=="QA_CUSTOM"][0]
rec("XR-10c",x["name"]=="Đổi tên" and x["updatedAt"]>x["createdAt"],"no stale cache: name=%s updated>created=%s"%(x["name"],x["updatedAt"]>x["createdAt"]))
# XR-08 all soft-deleted
sql("update identity.roles set deleted_at=now() where deleted_at is null")
s,h,j,t=call(tok=DBADMIN)
rec("XR-08",s==200 and j["data"]==[] and j["success"] is True and '"data":[]' in t and nostore(h),"%s %s"%(s,t[:120]))
s2=call(tok=DBSTAFF); s3=call(tok="")
rec("XR-08b (empty DB: authz still enforced)",d(s2)==(403,"FORBIDDEN") and d(s3)==(401,"MISSING_ACCESS_TOKEN"),"%s %s"%(d(s2),d(s3)))
# restore
sql("delete from identity.roles where code like 'QA\\_%' or code in ('AAA_QA','ZZZ_QA')")
sql("update identity.roles set deleted_at=null where code in ('ADMIN','CUSTOMER','STAFF')")
sql("delete from identity.roles where deleted_at is not null and code not in ('ADMIN','CUSTOMER','STAFF')")
sql("alter system reset log_statement; select pg_reload_conf();")
rec("XR-cleanup",snap()==base,"roles table restored to pre-test snapshot=%s"%(snap()==base))
