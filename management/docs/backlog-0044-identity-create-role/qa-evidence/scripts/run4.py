import sys,os; sys.path.insert(0,os.path.dirname(os.path.abspath(__file__)))
from q import *
D=os.path.join(os.path.dirname(os.path.abspath(__file__)),"..")
st=json.load(open(D+"/login-state.json")); T={k:open(D+"/tok-%s.txt"%k).read().strip() for k in ("adm","stf","cus")}
def post(b,tok): return call(P,"POST",tok=tok,body=b)
c="REAL_"+secrets.token_hex(3).upper(); admid=st["users"]["adm"][1]
r=post({"code":c.lower(),"name":"Real login role","description":"created with real login token"},T["adm"])
rec("XC-01 (real login) ADMIN create 201",r[0]==201 and r[2]["data"]["code"]==c and set(r[2]["data"])==K8 and r[1].get("location")=="/api/v1/roles/"+r[2]["data"]["id"],"%s %s"%(r[0],(r[2] or {}).get("data")))
a=sql("select actor_user_id::text||'|'||coalesce(user_id::text,'NULL')||'|'||result from identity.user_security_events where event_type='ROLE_CREATED' and metadata->>'roleCode'='%s'"%c)
rec("XC-21 (real login) actor_user_id = real admin id, user_id NULL",a==admid+"|NULL|SUCCESS",a)
r=post({"code":uc if False else "REAL_"+secrets.token_hex(3).upper(),"name":"x"},T["stf"]); rec("XC-03 (real login) STAFF 403",(r[0],err(r[2]))==(403,"FORBIDDEN"),"%s %s"%(r[0],err(r[2])))
r=post({"code":"REAL_"+secrets.token_hex(3).upper(),"name":"x"},T["cus"]); rec("XC-04 (real login) CUSTOMER 403",(r[0],err(r[2]))==(403,"FORBIDDEN"),"%s %s"%(r[0],err(r[2])))
n=sql("select count(*) from identity.roles where code like 'REAL\\_%'"); rec("(real login) denied calls created nothing",n=="1",n)
g=call(tok=T["adm"]); rec("XC-25 (real login) GET /roles lists new role, isSystem=false",g[0]==200 and any(x["code"]==c and x["isSystem"] is False and x["isAssignable"] is True for x in g[2]["data"]),"%s n=%d"%(g[0],len(g[2]["data"])))
g=call(tok=T["stf"]); rec("XC-33 (real login) STAFF GET 403",g[0]==403,"%s"%g[0])
# Refresh flow still works? token for role created; ADMIN token claims
cl=lambda t: json.loads(base64.urlsafe_b64decode(t.split(".")[1]+"=="))
rec("(real login) ADMIN JWT has role:manage and role:read",{"role:manage","role:read"}<=set(cl(T["adm"])["perms"]),"")
print("\nSUMMARY",sum(1 for r in RES if r[1]),"pass",sum(1 for r in RES if not r[1]),"fail")
