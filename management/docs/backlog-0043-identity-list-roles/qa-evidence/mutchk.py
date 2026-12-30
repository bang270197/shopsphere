import sys,os; sys.path.insert(0,os.path.dirname(os.path.abspath(__file__)))
from q import *
exec(open(os.path.join(os.path.dirname(os.path.abspath(__file__)),"run1.py")).read().split("base=snap()")[0].split("from q import *")[1])
fails=[]
def ck(n,ok):
    if not ok: fails.append(n)
try:
    ca=sql("select created_at from identity.roles where code='ADMIN'")
    # insert ties in reverse alphabetical order, null desc, early/late, soft-deleted, non-assignable
    sql("""insert into identity.roles(code,name,description,is_system,is_assignable,created_at,updated_at,deleted_at) values
     ('ZZZ_QA','z',null,false,false,'%s','%s',null),('MMM_QA','m','d',false,true,'%s','%s',null),('AAA_QA','a','d',false,true,'%s','%s',null),
     ('GONE_QA','g','d',false,true,'%s','%s',now()),('ZZ_EARLY','e','d',false,true,'2020-01-01T00:00:00Z','2020-01-01T00:00:00Z',null),('AA_LATE','l','d',false,true,'2030-01-01T00:00:00Z','2030-01-01T00:00:00Z',null)"""%((ca,)*8))
    sql("update identity.roles set updated_at=created_at+interval '1 day' where code='MMM_QA'")
    s,h,j,t=call(tok=DBADMIN)
    ck("200",s==200)
    ck("equals-DB(order/filter/values)",s==200 and j["data"]==expected())
    ck("order-codes",s==200 and [x["code"] for x in j["data"]]==["ZZ_EARLY","AAA_QA","ADMIN","CUSTOMER","MMM_QA","STAFF","ZZZ_QA","AA_LATE"])
    ck("no-deleted",s==200 and "GONE_QA" not in t)
    ck("8keys",s==200 and all(set(x)==K8 for x in j["data"]))
    ck("null-desc",s==200 and [x for x in j["data"] if x["code"]=="ZZZ_QA"][0]["description"] is None)
    ck("flags",s==200 and [x for x in j["data"] if x["code"]=="ZZZ_QA"][0]["isSystem"] is False and [x for x in j["data"] if x["code"]=="ZZZ_QA"][0]["isAssignable"] is False and [x for x in j["data"] if x["code"]=="ADMIN"][0]["isSystem"] is True)
    ck("count",s==200 and len(j["data"])==8)
    ck("no-store200",nostore(h))
    for n,tk in [("staff",DBSTAFF),("cust",DBCUST),("oldadmin",OLDADMIN),("manage",MANAGEONLY)]:
        r=call(tok=tk); ck("403-"+n,d(r)==(403,"FORBIDDEN"))
    ck("401",d(call(tok=""))==(401,"MISSING_ACCESS_TOKEN"))
    ck("401-bad",d(call(tok="garbage.x.y"))==(401,"INVALID_ACCESS_TOKEN"))
    r=call(method="POST",tok=DBADMIN); ck("405",d(r)==(405,"METHOD_NOT_ALLOWED") and r[1].get("allow")=="GET")
    r=call(method="DELETE",tok=DBSTAFF); ck("405-order-403",d(r)==(403,"FORBIDDEN"))
    r=call(method="PUT",tok=""); ck("405-order-401",d(r)==(401,"MISSING_ACCESS_TOKEN"))
    ck("400",d(call(hdr=False))==(400,"CLIENT_MESSAGE_ID_INVALID"))
    r=call(P+"?page=1&keyword=x&sort=name",tok=DBADMIN); ck("query-ignored",r[0]==200 and r[2]["data"]==j["data"])
    ck("roleread-only-200",call(tok=ONLYREAD)[0]==200)
    ck("nostore403",nostore(call(tok=DBSTAFF)[1]))
    sql("update identity.roles set deleted_at=now() where deleted_at is null")
    r=call(tok=DBADMIN); ck("empty-200",r[0]==200 and r[2]["data"]==[])
finally:
    sql("update identity.roles set deleted_at=null where code in ('ADMIN','CUSTOMER','STAFF')")
    sql("delete from identity.roles where code in ('ZZZ_QA','MMM_QA','AAA_QA','GONE_QA','ZZ_EARLY','AA_LATE')")
try: print(sql("select count(*) from identity.roles where deleted_at is null"))
except Exception: pass
print("RESULT","KILLED" if fails else "SURVIVED","|",",".join(fails))
