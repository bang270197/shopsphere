import subprocess,os,re,sys
S="/private/tmp/claude-502/-Users-nguyenngocbang-Main-vibecode-shopsphere-management/4c681eef-59d7-4a13-8a9c-76e34272312d/scratchpad/r2"
M=S+"/mut"; J=M+"/src/main/java/com/shopsphere/"
SC="common/security/SecurityConfig.java"; GE="common/error/GlobalExceptionHandler.java"
A=".requestMatchers(USERS_PATH, USER_DETAIL_PATH).hasAuthority(USER_READ_AUTHORITY)"
muts={
"W1 all-method matcher -> GET-only (POST/PUT.. fall to denyAll)":[(SC,A,".requestMatchers(HttpMethod.GET, USERS_PATH, USER_DETAIL_PATH).hasAuthority(USER_READ_AUTHORITY)")],
"W2a order inverted: non-GET only authenticated() (CUSTOMER gets 405 instead of 403)":[(SC,A,".requestMatchers(HttpMethod.GET, USERS_PATH, USER_DETAIL_PATH).hasAuthority(USER_READ_AUTHORITY).requestMatchers(USERS_PATH, USER_DETAIL_PATH).authenticated()")],
"W2b order inverted: non-GET permitAll (anonymous gets 405 instead of 401)":[(SC,A,".requestMatchers(HttpMethod.GET, USERS_PATH, USER_DETAIL_PATH).hasAuthority(USER_READ_AUTHORITY).requestMatchers(USERS_PATH, USER_DETAIL_PATH).permitAll()")],
"W3a wrong Allow header (GET, POST)":[(GE,".status(statusCode).headers(headers).body(responses.failure(errorCode))",".status(statusCode).headers(headers).header(\"Allow\", \"GET, POST\").body(responses.failure(errorCode))")],
"W3b Allow header dropped":[(GE,".status(statusCode).headers(headers).body(responses.failure(errorCode))",".status(statusCode).body(responses.failure(errorCode))")],
"W4a deeper path opened: /users/**":[(SC,'USER_DETAIL_PATH = "/api/v1/users/*"','USER_DETAIL_PATH = "/api/v1/users/**"')],
"W3c Allow header replaced (set, not add) with GET, POST":[(GE,".status(statusCode).headers(headers).body(responses.failure(errorCode))",".status(statusCode).headers(h -> { h.putAll(headers); h.set(\"Allow\", \"GET, POST\"); }).body(responses.failure(errorCode))")],
"W4c deeper path opened: /users/*/roles permitAll":[(SC,A,A+".requestMatchers(\"/api/v1/users/*/roles\").permitAll()")],
"W5 hasAuthority wrong (user:update) on all methods":[(SC,A,".requestMatchers(USERS_PATH, USER_DETAIL_PATH).hasAuthority(\"user:update\")")],
}
only=sys.argv[1:]
out=open(S+"/../ev2/mutation-405-results.txt","a")
for name,edits in muts.items():
    key=name.split()[0]
    if only and key not in only: continue
    subprocess.run(["rsync","-a","--exclude","target",S+"/clean/src/","%s/src/"%M],check=True)
    ok=True
    for f,old,new in edits:
        p=J+f; t=open(p).read()
        if t.count(old)!=1: ok=False; print("EDIT NOT APPLIED",name,t.count(old)); break
        open(p,"w").write(t.replace(old,new))
    if not ok: out.write(key+" EDIT-FAILED\n"); continue
    env=dict(os.environ,DOCKER_HOST="unix://"+os.path.expanduser("~/.kiri/run/docker.sock"))
    r=subprocess.run(["sh","./mvnw","-B","test","-Dtest=UserDetail*,UserList*,StrictUuidTest,SecurityEnvelopeTest","-Dsurefire.failIfNoSpecifiedTests=false"],cwd=M,env=env,capture_output=True,text=True)
    o=r.stdout
    fails=sorted(set(re.findall(r"\[ERROR\]\s+(?:Run \d+: )?(\w+\.\w+)(?=[:\[ ])",o)))
    comp="COMPILE-ERROR" if "COMPILATION ERROR" in o else ""
    summ=re.findall(r"Tests run: \d+, Failures: \d+, Errors: \d+, Skipped: \d+\n",o)
    status="KILLED" if r.returncode!=0 else "SURVIVED"
    line="%s => %s %s %s | %s"%(name,status,comp,(summ[-1].strip() if summ else ""),fails[:10])
    print(line,flush=True); out.write(line+"\n"); out.flush()
