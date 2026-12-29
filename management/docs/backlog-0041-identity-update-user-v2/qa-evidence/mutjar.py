import subprocess,os,sys,shutil,time,re
src=open("mut41.py").read().split("TESTS=")[0]
exec(src)
env=dict(os.environ,DOCKER_HOST="unix://"+os.path.expanduser("~/.kiri/run/docker.sock"))
for key in sys.argv[1:]:
    name=[n for n in M if n.split()[0]==key][0]; d=S+"/mj_"+key
    shutil.rmtree(d,ignore_errors=True); subprocess.run(["rsync","-a","--exclude","target",S+"/clean/",d+"/"],check=True)
    J=d+"/src/main/java/com/shopsphere/"
    for f,old,new in M[name]:
        t=open(J+f).read(); assert t.count(old)==1,(f,old[:40]); open(J+f,"w").write(t.replace(old,new))
    r=subprocess.run(["sh","./mvnw","-B","-q","-Dmaven.test.skip=true","package"],cwd=d,capture_output=True,text=True,env=env)
    jar=d+"/target/shopsphere-backend-0.0.1-SNAPSHOT.jar"
    if not os.path.exists(jar): print(key,"BUILD FAILED",r.stdout[-600:]); continue
    subprocess.run('docker rm -f qaq41-pg; docker run -d --name qaq41-pg -e POSTGRES_USER=shopsphere -e POSTGRES_PASSWORD=<local-dev-db-password> -e POSTGRES_DB=shopsphere -p 55451:5432 postgres:16-alpine',shell=True,env=env,capture_output=True); time.sleep(7)
    penv=dict(os.environ,SPRING_PROFILES_ACTIVE="dev",POSTGRES_PORT="55451",JWT_SECRET="<redacted-local-dev-secret>",SERVER_PORT="18088")
    p=subprocess.Popen(["java","-jar",jar],env=penv,stdout=open(S+"/ev/mjapp-%s.log"%key,"w"),stderr=subprocess.STDOUT)
    time.sleep(22)
    o=""
    for sc in os.environ.get("SCRIPTS","uv.py").split(","):
        x=subprocess.run(["python3",sc],cwd=S+"/s",env=dict(os.environ,QA_PORT="18088",ROUNDS="15",DOCKER_HOST=env["DOCKER_HOST"]),capture_output=True,text=True,timeout=1200); o+=x.stdout+x.stderr[-800:]
    p.terminate(); p.wait(); open(S+"/ev/mj-%s-uv-output.txt"%key,"w").write(o)
    fails=[l.split("|")[0].strip() for l in o.splitlines() if l.startswith("FAIL")]
    line="%s | %s | black-box uv.py -> %s | failing: %s"%(key,name,"KILLED" if fails or "Traceback" in o else "SURVIVED",fails)
    print(line,flush=True); open(S+"/ev/mutation-blackbox.txt","a").write(line+"\n")
    shutil.rmtree(d,ignore_errors=True)
