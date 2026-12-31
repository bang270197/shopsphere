import sys,os; sys.path.insert(0,os.path.dirname(os.path.abspath(__file__)))
from q import *
def uc(p="CC"): return p+"_"+secrets.token_hex(4).upper()
def post(b,tok=ADMIN,**kw): return call(P,"POST",tok=tok,body=b,**kw)
def cnt(): return sql("select (select count(*) from identity.roles)||'|'||(select count(*) from identity.user_security_events where event_type='ROLE_CREATED')")
LOG=os.environ.get("APPLOG","ev/app-recheck.log"); l0=sum(1 for _ in open(LOG))
for fld in ["name","description"]:
    for nm,tpl in [("NUL start","\\u0000abc"),("NUL middle","ab\\u0000cd"),("NUL end","abc\\u0000"),("U+0001","a\\u0001b"),("U+001F","a\\u001fb"),("U+007F","a\\u007fb"),("U+0008","a\\u0008b"),("U+000B VT","a\\u000bb"),("U+000C FF","a\\u000cb"),("U+0000 only","\\u0000"),("U+001B ESC","\\u001bx")]:
        c=uc(); body='{"code":"%s","name":"%s"%s}'%(c,tpl if fld=="name" else "ok",(',"description":"%s"'%tpl) if fld=="description" else "")
        b4=cnt(); r=post(body,ctype="application/json"); a4=cnt()
        det=json.dumps((r[2] or {}).get("error",{}).get("details"),ensure_ascii=False)
        echo=any(x in r[3] for x in ["abc","ab\\u","\\u0000"]) and False
        ok=(r[0],err(r[2]))==(400,"VALIDATION_ERROR") and fld in det and b4==a4 and "\\u0000" not in r[3] and "\u0000" not in r[3]
        rec("QA-03 %s %s -> 400 VALIDATION_ERROR, no row/audit"%(fld,nm),ok,"%s %s details=%s"%(r[0],err(r[2]),det))
# both fields at once; code in details only
r=post('{"code":"%s","name":"a\\u0000","description":"b\\u0001"}'%uc(),ctype="application/json"); d=(r[2] or {}).get("error",{}).get("details",{}); rec("QA-03 both fields -> details name+description",r[0]==400 and set(d)=={"name","description"},"%s"%d)
# no value echo with distinctive marker
r=post('{"code":"%s","name":"MARKERxyz\\u0000"}'%uc(),ctype="application/json"); rec("QA-03 no value echo",r[0]==400 and "MARKERxyz" not in r[3],"%s"%r[3][:200])
# valid whitespace controls
for nm,ch in [("TAB","\\t"),("LF","\\n"),("CR","\\r"),("CRLF","\\r\\n")]:
    c=uc(); body='{"code":"%s","name":"in%sner","description":"de%ssc"}'%(c,ch,ch); r=post(body,ctype="application/json")
    ok=r[0]==201 and sql("select count(*) from identity.roles where code='%s'"%c)=="1"
    rec("QA-03b inner %s in name+description -> 201"%nm,ok,"%s %s"%(r[0],err(r[2])))
    c=uc(); r=post('{"code":"%s","name":"%sNm%s","description":"%sDd%s"}'%(c,ch,ch,ch,ch),ctype="application/json"); rec("QA-03b edge %s trimmed -> 201"%nm,r[0]==201 and r[2]["data"]["name"]=="Nm" and r[2]["data"]["description"]=="Dd","%s %s"%(r[0],(r[2] or {}).get("data",{}).get("name")))
# normal unicode still fine, DEL-adjacent chars
c=uc(); r=post({"code":c,"name":"Tên ĐẸP 日本 😀 \u0080\u009f","description":"ok"}); rec("QA-03c C1 controls U+0080/U+009F and unicode (record)",r[0] in(201,400) and r[0]!=500,"%s %s"%(r[0],err(r[2])))
# code with controls still 400
for ch in ["\\u0000","\\u0001","\\u007f"]:
    r=post('{"code":"AB%sCD","name":"n"}'%ch,ctype="application/json"); rec("QA-03d code with %s -> 400"%ch,(r[0],err(r[2]))==(400,"VALIDATION_ERROR"),"%s"%r[0])
# log scan since start
new=open(LOG).read().split("\n")[l0:]
errs=[x for x in new if " ERROR " in x]; st=[x for x in new if x.startswith("\tat ") or x.startswith("    at ")]
rec("QA-03 log: 0 ERROR lines during rejected-input run (only WARN)",len(errs)==0 and len(st)==0,"ERROR=%d stack=%d lines=%d"%(len(errs),len(st),len(new)))
print("\nSUMMARY",sum(1 for r in RES if r[1]),"pass",sum(1 for r in RES if not r[1]),"fail")
