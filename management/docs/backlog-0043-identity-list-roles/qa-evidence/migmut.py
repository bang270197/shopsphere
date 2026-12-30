import subprocess,os,sys,shutil,time
SP=os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
W=SP+"/mut/work"; J=SP+"/jb"; V="src/main/resources/db/migration/V6__identity_role_read_permission.sql"
env=dict(os.environ,DOCKER_HOST="unix://"+os.path.expanduser("~/.kiri/run/docker.sock"))
def psql(q):
    return subprocess.run(["docker","exec","-i","qa43-pgf","psql","-U","shopsphere","-d","shopsphere","-At","-v","ON_ERROR_STOP=0"],input=q,capture_output=True,text=True,env=env).stdout.strip()
def reset(): psql("drop schema if exists identity cascade; drop table if exists public.flyway_schema_history;")
def run(jar,target=None,wait=True):
    e2=dict(env,SPRING_PROFILES_ACTIVE="dev",POSTGRES_PORT="55454",POSTGRES_DB="shopsphere",JWT_SECRET="<redacted-local-dev-secret>",SERVER_PORT="18096")
    if target: e2["SPRING_FLYWAY_TARGET"]=str(target)
    pr=subprocess.Popen(["java","-jar",jar],env=e2,stdout=subprocess.DEVNULL,stderr=subprocess.STDOUT)
    up=False
    for i in range(30):
        time.sleep(2)
        if pr.poll() is not None: break
        if subprocess.run(["curl","-s","-o","/dev/null","-m","2","localhost:18096/actuator/health"]).returncode==0: up=True;break
    if pr.poll() is None: pr.terminate(); pr.wait()
    return up
Q="select (select count(*) from identity.role_permissions rp join identity.roles r on r.id=rp.role_id where r.code='%s' and rp.deleted_at is null) from (select 1) x"
def counts(): return "A%s/S%s/C%s/rr%s"%(psql(Q%"ADMIN"),psql(Q%"STAFF"),psql(Q%"CUSTOMER"),psql("select count(*) from identity.permissions where code='role:read' and deleted_at is null"))
orig=open(J+"/"+V).read()
MV=[("MV1","also grant role:read to STAFF",lambda s:s.replace("WHERE r.code = 'ADMIN'","WHERE r.code IN ('ADMIN','STAFF')")),
("MV2","no NOT EXISTS guards (non-idempotent)",lambda s:s.replace("WHERE NOT EXISTS (\n    SELECT 1 FROM identity.permissions WHERE code = 'role:read' AND deleted_at IS NULL\n)","").replace("  AND NOT EXISTS (\n      SELECT 1 FROM identity.role_permissions rp\n      WHERE rp.role_id = r.id AND rp.permission_id = p.id AND rp.deleted_at IS NULL\n  )","")),
("MV3","permission code typo role:view",lambda s:s.replace("'role:read'","'role:view'")),
("MV4","not granted to ADMIN",lambda s:s.replace("WHERE r.code = 'ADMIN'","WHERE r.code = 'NOBODY'")),
("MV5","role:read granted to CUSTOMER instead of ADMIN",lambda s:s.replace("WHERE r.code = 'ADMIN'","WHERE r.code = 'CUSTOMER'"))]
out=open(SP+"/ev/mutation-results.txt","a")
for mid,desc,fn in MV:
    subprocess.run(["rsync","-a","--exclude","target",J+"/src/",W+"/src/"],check=True)
    n=fn(orig); assert n!=orig,mid
    open(W+"/"+V,"w").write(n)
    r=subprocess.run(["sh","./mvnw","-B","-q","package","-Dmaven.test.skip=true"],cwd=W,env=env,capture_output=True,text=True)
    if r.returncode: out.write("%s|%s|BUILD-FAIL\n"%(mid,desc)); continue
    jar=SP+"/mut/%s.jar"%mid; shutil.copy(W+"/target/shopsphere-backend-0.0.1-SNAPSHOT.jar",jar)
    reset(); upA=run(jar); a=counts()
    reset(); run(jar,target=5); psql("insert into identity.permissions(code,name,resource,action) values('role:read','manual','role','read'); insert into identity.role_permissions(role_id,permission_id) select r.id,p.id from identity.roles r, identity.permissions p where r.code='ADMIN' and p.code='role:read'")
    upB=run(jar); b=counts()
    killed=not(upA and a=="A14/S3/C3/rr1" and upB and b=="A14/S3/C3/rr1")
    out.write("%s|%s|%s | fresh up=%s %s | V5+manual up=%s %s\n"%(mid,desc,"KILLED" if killed else "SURVIVED",upA,a,upB,b)); out.flush(); print(mid,killed,upA,a,upB,b,flush=True); os.remove(jar)
subprocess.run(["rsync","-a","--exclude","target",J+"/src/",W+"/src/"])
reset()
