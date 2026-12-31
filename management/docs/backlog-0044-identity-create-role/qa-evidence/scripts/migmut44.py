import subprocess,os,sys,shutil,time
SP=os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
W=SP+"/mut/workm"; J=SP+"/jb"; V="src/main/resources/db/migration/V7__identity_role_code_unique.sql"
env=dict(os.environ,DOCKER_HOST="unix://"+os.path.expanduser("~/.kiri/run/docker.sock"))
def psql(q,ok=False):
    r=subprocess.run(["docker","exec","-i","qa44-pgf","psql","-U","shopsphere","-d","shopsphere","-At","-v","ON_ERROR_STOP=1"],input=q,capture_output=True,text=True,env=env)
    return (r.returncode,r.stdout.strip()+r.stderr.strip())
def reset(): psql("drop schema if exists identity cascade; drop table if exists public.flyway_schema_history;")
def run(jar,target=None):
    e2=dict(env,SPRING_PROFILES_ACTIVE="dev",POSTGRES_PORT="55462",POSTGRES_DB="shopsphere",JWT_SECRET=open(SP+"/secret.txt").read().strip(),SERVER_PORT="18116")
    if target: e2["SPRING_FLYWAY_TARGET"]=str(target)
    pr=subprocess.Popen(["java","-jar",jar],env=e2,stdout=subprocess.DEVNULL,stderr=subprocess.STDOUT); up=False
    for i in range(30):
        time.sleep(2)
        if pr.poll() is not None: break
        if subprocess.run(["curl","-s","-o","/dev/null","-m","2","localhost:18116/actuator/health"]).returncode==0: up=True;break
    if pr.poll() is None: pr.terminate(); pr.wait()
    return up
SNAP="select count(*)||'|'||md5(string_agg(x::text,',' order by x::text)) from identity.roles x"
orig=open(J+"/"+V).read()
MV=[("MV1","index on code (not UPPER)",lambda s:s.replace("(upper(code))","(code)")),
("MV2","index with WHERE deleted_at IS NULL",lambda s:s.replace("ON identity.roles (upper(code));","ON identity.roles (upper(code)) WHERE deleted_at IS NULL;")),
("MV3","old ux_roles_code not dropped",lambda s:s.replace("DROP INDEX IF EXISTS identity.ux_roles_code;","")),
("MV4","duplicate guard DO block removed",lambda s:s[s.index("CREATE UNIQUE INDEX"):]),
("MV5","non-unique index",lambda s:s.replace("CREATE UNIQUE INDEX","CREATE INDEX")),
("MV6","index renamed uq_roles_code2",lambda s:s.replace("uq_roles_code ON","uq_roles_code2 ON")),
("MV7","not idempotent (no IF NOT EXISTS / IF EXISTS)",lambda s:s.replace("CREATE UNIQUE INDEX IF NOT EXISTS","CREATE UNIQUE INDEX").replace("DROP INDEX IF EXISTS","DROP INDEX")),
("MV8","guard ignores soft-deleted rows",lambda s:s.replace("FROM identity.roles GROUP BY upper(code)","FROM identity.roles WHERE deleted_at IS NULL GROUP BY upper(code)")),
("MV9","guard rewrites data instead of failing (deletes dup)",lambda s:s.replace("RAISE EXCEPTION","RAISE NOTICE").replace("IF EXISTS (SELECT 1 FROM identity.roles GROUP BY upper(code) HAVING count(*) > 1) THEN","IF EXISTS (SELECT 1 FROM identity.roles GROUP BY upper(code) HAVING count(*) > 1) THEN\n        UPDATE identity.roles SET code = upper(code) || '_' || id WHERE code <> upper(code);")),
]
out=open(SP+"/ev/mutation-results.txt","a")
for mid,desc,fn in MV:
    subprocess.run(["rsync","-a","--exclude","target",J+"/src/",W+"/src/"],check=True)
    n=fn(orig); assert n!=orig,mid
    open(W+"/"+V,"w").write(n)
    r=subprocess.run(["sh","./mvnw","-B","-q","package","-Dmaven.test.skip=true"],cwd=W,env=env,capture_output=True,text=True)
    if r.returncode: out.write("%s|%s|BUILD-FAIL\n"%(mid,desc)); out.flush(); continue
    jar=SP+"/mut/%s.jar"%mid; shutil.copy(W+"/target/shopsphere-backend-0.0.1-SNAPSHOT.jar",jar)
    fails=[]
    # (a) duplicate DB must fail, data intact
    reset(); run(jar,6); psql("insert into identity.roles(code,name) values('dup_role','a'),('DUP_ROLE','b'); insert into identity.roles(code,name,deleted_at) values('Gone2','a',now()),('GONE2','b',null);")
    s0=psql(SNAP)[1]; up=run(jar); s1=psql(SNAP)[1]
    if up: fails.append("dup-DB-upgrade-succeeded")
    if s0!=s1: fails.append("dup-data-changed")
    # (b) normal upgrade and index shape
    reset(); run(jar,6); psql("insert into identity.roles(code,name) values('custom_x','a')"); up2=run(jar)
    if not up2: fails.append("normal-upgrade-failed")
    else:
        idx=psql("select indexname||'|'||indexdef from pg_indexes where schemaname='identity' and tablename='roles' order by 1")[1]
        if "uq_roles_code ON" not in idx or "upper(" not in idx or "UNIQUE" not in idx or "WHERE" in idx: fails.append("index-shape:"+idx.replace("\n"," ; ")[:120])
        if "ux_roles_code" in idx: fails.append("old-index-kept")
        if psql("insert into identity.roles(code,name) values('zz_aa','a'),('ZZ_AA','b')")[0]==0: fails.append("case-dup-allowed")
        psql("insert into identity.roles(code,name,deleted_at) values('SD_AA','a',now())")
        if psql("insert into identity.roles(code,name) values('sd_aa','a')")[0]==0: fails.append("softdel-reuse-allowed")
        sc=open(W+"/"+V).read()
        if psql(sc)[0]!=0: fails.append("rerun-failed")
    out.write("%s|%s|%s\n"%(mid,desc,"KILLED by "+",".join(fails) if fails else "SURVIVED")); out.flush(); print(mid,fails,flush=True); os.remove(jar)
subprocess.run(["rsync","-a","--exclude","target",J+"/src/",W+"/src/"]); reset()
