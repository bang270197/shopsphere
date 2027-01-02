import os
exec(open(os.environ["S"]+"/qa.py").read())
def tok2(iat,exp):
    h=b64(json.dumps({"alg":"HS256","typ":"JWT"}).encode())
    p=b64(json.dumps({"sub":ADMIN_ID,"iss":"shopsphere","aud":["shopsphere-api"],"iat":iat,"exp":exp,"jti":str(uuid.uuid4()),"roles":["ADMIN"],"perms":APERMS}).encode())
    return h+"."+p+"."+b64(hmac.new(SECRET,(h+"."+p).encode(),hashlib.sha256).digest())
i,c=newrole(); now=int(time.time())
r=patch(i,{"name":"x"},tok2(now-2000,now-1000)); chk("XRU-04 expired (retest iat<exp)",r,401,"ACCESS_TOKEN_EXPIRED")
r=patch(i,{"name":"x"},tok(ADMIN_ID,["ADMIN"],APERMS,aud="wrong")); chk("XRU-04 wrong audience",r,401)
r=patch(i,{"name":"x"},tok(ADMIN_ID,["ADMIN"],APERMS,iss="evil")); chk("XRU-04 wrong issuer",r,401)
print("roles version != 0 (system):",sql("select code,version from identity.roles where is_system and version<>0") or "none")
# XRU-24 statement logging
sql("alter system set log_statement='all'"); sql("select pg_reload_conf()"); time.sleep(1)
def roleq(): 
    out=subprocess.run(["docker","logs","qa0045-pg"],capture_output=True,text=True); return (out.stdout+out.stderr).count("identity.roles")
marks={}
def probe(nm,fn):
    a=roleq(); fn(); time.sleep(0.5); marks[nm]=roleq()-a
probe("warmup",lambda: patch(i,{"name":"w"}))
probe("no token",lambda: req("PATCH","/roles/"+i,None,{"name":"x"}))
probe("bad token",lambda: patch(i,{"name":"x"},T_BADSIG))
probe("STAFF 403",lambda: patch(i,{"name":"x"},T_STAFF))
probe("bad id 400",lambda: patch("abc",{"name":"x"}))
probe("bad body 400 (unsupported)",lambda: patch(i,{"code":"x"}))
probe("bad body 400 (empty)",lambda: patch(i,{}))
probe("validation 400",lambda: patch(i,{"name":""}))
probe("valid PATCH (control)",lambda: patch(i,{"name":"ctrl"}))
print("roles-table statements per request:",marks)
rec("XRU-24",all(marks[k]==0 for k in ["no token","bad token","STAFF 403","bad id 400","bad body 400 (unsupported)","bad body 400 (empty)","validation 400"]) and marks["valid PATCH (control)"]>0,str(marks))
sql("alter system reset log_statement"); sql("select pg_reload_conf()")
# XRU-29 DB down
subprocess.run(["docker","stop","qa0045-pg"],capture_output=True); time.sleep(2)
r=patch(i,{"name":"down"}); print("DB DOWN:",r[0],r[3][:200])
rec("XRU-29",r[0] in(500,503) and r[2] and r[2].get("success") is False and b"jdbc" not in r[3].lower() and b"postgres" not in r[3].lower() and b"Exception" not in r[3],f"{r[0]} {err(r[2])} body={r[3][:160]}")
subprocess.run(["docker","start","qa0045-pg"],capture_output=True); time.sleep(8)
r=patch(i,{"name":"back"}); rec("XRU-29 recovery",r[0]==200,f"{r[0]} after DB restart")
