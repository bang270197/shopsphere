import subprocess,os,sys,shutil,time
SP=os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
W=SP+"/mut/work"; J=SP+"/jb"
env=dict(os.environ,DOCKER_HOST="unix://"+os.path.expanduser("~/.kiri/run/docker.sock"))
B="src/main/java/com/shopsphere/"
CRQ=B+"identity/dto/CreateRoleRequest.java"; WR=B+"identity/service/RoleCreateWriter.java"; REPO=B+"identity/repository/RoleRepository.java"; SEC=B+"common/security/SecurityConfig.java"; CTL=B+"identity/controller/RoleController.java"; SVC=B+"identity/service/RoleCreateService.java"
M=[
("M01","remove toUpperCase (code stored as sent)",CRQ,"return value.toUpperCase(Locale.ROOT);","return value;"),
("M02","existence check ignores soft-deleted rows",REPO,"where upper(code) = upper(:code))","where upper(code) = upper(:code) and deleted_at is null)"),
("M03","do not translate unique violation (race -> 500)",WR,"static RuntimeException translate(DataIntegrityViolationException e) {","static RuntimeException translate(DataIntegrityViolationException e) {\n        if (true) return e;"),
("M04","no audit event saved",WR,"securityEvents.save(SecurityEvent.builder()","java.util.Objects.requireNonNull(SecurityEvent.builder()"),
("M05","remove @Transactional on writer",WR,"@Transactional\n    public Role create","public Role create"),
("M06","is_system=true",WR,", false, true));",", true, true));"),
("M07","is_assignable=false",WR,", false, true));",", false, false));"),
("M08","SecurityConfig POST needs role:read",SEC,'ROLE_MANAGE_AUTHORITY = "role:manage"','ROLE_MANAGE_AUTHORITY = "role:read"'),
("M09","UNSUPPORTED_FIELD check disabled",CRQ,"if (unsupported.isEmpty()) {","if (true || unsupported.isEmpty()) {"),
("M10","Location header removed",CTL,'                    .location(URI.create("/api/v1/roles/" + data.id()))\n',''),
("M11","status 200 instead of 201",CTL,"ResponseEntity.status(HttpStatus.CREATED)","ResponseEntity.status(HttpStatus.OK)"),
("M12","audit user_id = actor (not null)",WR,".userId(null)",".userId(actorId)"),
("M13","no trimming of code/name",CRQ,"node.asText().strip();\n        if (value.isEmpty()) {\n            errors.put(field","node.asText();\n        if (value.isBlank()) {\n            errors.put(field"),
("M14","name max 101",CRQ,"MAX_NAME_LENGTH = 100","MAX_NAME_LENGTH = 101"),
("M15","description max 256",CRQ,"MAX_DESCRIPTION_LENGTH = 255","MAX_DESCRIPTION_LENGTH = 256"),
("M16","code min length 3",CRQ,"[A-Za-z0-9_]{4,50}","[A-Za-z0-9_]{3,50}"),
("M17","blank description kept as empty string",CRQ,"if (value.isEmpty()) {\n            return null;","if (value.isEmpty()) {\n            return value;"),
("M18","existence check case-sensitive (index is backstop)",REPO,"where upper(code) = upper(:code))","where code = :code)"),
("M19","POST matcher removed from SecurityConfig (falls to role:read)",SEC,"                        .requestMatchers(HttpMethod.POST, ROLES_PATH).hasAuthority(ROLE_MANAGE_AUTHORITY)\n",""),
("M20","no existence pre-check (index only)",WR,"if (roles.existsByCodeIgnoreCaseIncludingDeleted(request.code())) {","if (false) {"),
("M22","service @PreAuthorize removed (SecurityConfig remains)",SVC,"""@PreAuthorize("hasAuthority('role:manage')")\n""",""),
("M23","CODE regex checked after upper-case (ß/ı become ASCII)",CRQ,"if (!CODE_FORMAT.matcher(value).matches()) {","value = value.toUpperCase(Locale.ROOT);\n        if (!CODE_FORMAT.matcher(value).matches()) {"),
]
only=sys.argv[1:]
out=open(SP+"/ev/mutation-results.txt","a")
for mid,desc,f,old,new in M:
    if only and mid not in only: continue
    subprocess.run(["rsync","-a","--exclude","target",J+"/src/",W+"/src/"],check=True)
    p=W+"/"+f; s=open(p).read()
    if s.count(old)!=1: out.write("%s|%s|PATCH-MISS(%d)\n"%(mid,desc,s.count(old))); out.flush(); print(mid,"PATCH-MISS",s.count(old)); continue
    open(p,"w").write(s.replace(old,new))
    r=subprocess.run(["sh","./mvnw","-B","-q","package","-Dmaven.test.skip=true"],cwd=W,env=env,capture_output=True,text=True)
    if r.returncode:
        out.write("%s|%s|BUILD-FAIL|%s\n"%(mid,desc,(r.stdout+r.stderr)[-200:].replace("\n"," "))); out.flush(); print(mid,"build fail"); continue
    jar=SP+"/mut/%s.jar"%mid; shutil.copy(W+"/target/shopsphere-backend-0.0.1-SNAPSHOT.jar",jar)
    e2=dict(env,SPRING_PROFILES_ACTIVE="dev",POSTGRES_PORT="55460",POSTGRES_DB="shopsphere",JWT_SECRET=open(SP+"/secret.txt").read().strip(),SERVER_PORT="18115")
    lf=open(SP+"/ev/mapp-%s.log"%mid,"w"); pr=subprocess.Popen(["java","-jar",jar],env=e2,stdout=lf,stderr=subprocess.STDOUT)
    up=False
    for i in range(40):
        time.sleep(2)
        if subprocess.run(["curl","-s","-o","/dev/null","-m","2","localhost:18115/actuator/health"]).returncode==0: up=True;break
    res="APP-NOT-UP"
    if up:
        c=subprocess.run(["python3",SP+"/s/mutchk44.py"],env=dict(env,QA_PORT="18115",QA_PGC="qa44-pg"),capture_output=True,text=True)
        res=(c.stdout.strip().split("\n")[-1] if c.stdout.strip() else "ERR "+c.stderr[-200:].replace("\n"," "))
    pr.terminate(); pr.wait(); lf.close(); os.remove(jar)
    out.write("%s|%s|%s\n"%(mid,desc,res)); out.flush(); print(mid,res,flush=True)
subprocess.run(["rsync","-a","--exclude","target",J+"/src/",W+"/src/"])
