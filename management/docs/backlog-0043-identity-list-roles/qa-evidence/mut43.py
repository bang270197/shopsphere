import subprocess,os,sys,shutil,time
SP=os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
W=SP+"/mut/work"; J=SP+"/jb"
env=dict(os.environ,DOCKER_HOST="unix://"+os.path.expanduser("~/.kiri/run/docker.sock"))
B="src/main/java/com/shopsphere/"
REPO=B+"identity/repository/RoleRepository.java"; SEC=B+"common/security/SecurityConfig.java"; SVC=B+"identity/service/RoleListService.java"
RDR=B+"identity/service/RoleListReader.java"; CTL=B+"identity/controller/RoleController.java"; DTO=B+"identity/dto/RoleResponse.java"; MAP=B+"identity/mapper/RoleMapper.java"; ENT=B+"identity/domain/Role.java"
M=[
("M01a","JPQL where deletedAt is null removed (entity @SQLRestriction remains)",REPO,"            where r.deletedAt is null\n","            \n"),
("M01b","JPQL filter AND @SQLRestriction both removed",None,None,None),
("M02","order by created_at desc",REPO,"order by r.createdAt asc, r.code asc","order by r.createdAt desc, r.code asc"),
("M03","order by code only",REPO,"order by r.createdAt asc, r.code asc","order by r.code asc"),
("M04","order by created_at only (no code tiebreak)",REPO,"order by r.createdAt asc, r.code asc","order by r.createdAt asc"),
("M05","order by code desc as tiebreak",REPO,"order by r.createdAt asc, r.code asc","order by r.createdAt asc, r.code desc"),
("M06","SecurityConfig requires role:manage",SEC,'ROLE_READ_AUTHORITY = "role:read"','ROLE_READ_AUTHORITY = "role:manage"'),
("M07","SecurityConfig authenticated() only (service @PreAuthorize remains)",SEC,".requestMatchers(ROLES_PATH).hasAuthority(ROLE_READ_AUTHORITY)",".requestMatchers(ROLES_PATH).authenticated()"),
("M08","SecurityConfig authenticated() AND service @PreAuthorize removed",None,None,None),
("M09","SecurityConfig permitAll on roles",SEC,".requestMatchers(ROLES_PATH).hasAuthority(ROLE_READ_AUTHORITY)",".requestMatchers(ROLES_PATH).permitAll()"),
("M10","SecurityConfig roles only GET (405 becomes denyAll)",SEC,".requestMatchers(ROLES_PATH).hasAuthority(ROLE_READ_AUTHORITY)",".requestMatchers(HttpMethod.GET, ROLES_PATH).hasAuthority(ROLE_READ_AUTHORITY)"),
("M11","Bearer filter matcher for roles removed",SEC,",\n                                PathPatternRequestMatcher.withDefaults().matcher(ROLES_PATH)),",  "),"),
("M12","response adds extra field permissions",DTO,"Instant createdAt, Instant updatedAt) {","Instant createdAt, Instant updatedAt, java.util.List<String> permissions) {"),
("M13","isSystem/isAssignable swapped in query",REPO,"r.system, r.assignable,","r.assignable, r.system,"),
("M14","description null -> empty string",MAP,"    RoleResponse toResponse(RoleSummary summary);","    @Mapping(target = \"description\", expression = \"java(summary.description() == null ? \\\"\\\" : summary.description())\")\n    RoleResponse toResponse(RoleSummary summary);"),
("M15","list truncated to 2 items",RDR,"return mapper.toResponses(roles.findAllSummaries());","return mapper.toResponses(roles.findAllSummaries().stream().limit(2).toList());"),
("M16","no-store header removed (controller)",CTL,'                    .header(HttpHeaders.CACHE_CONTROL, CacheControl.noStore().getHeaderValue())\n',''),
("M17","createdAt/updatedAt swapped in query",REPO,"r.createdAt, r.updatedAt)","r.updatedAt, r.createdAt)"),
("M19","empty list -> 503 instead of 200 []",RDR,"return mapper.toResponses(roles.findAllSummaries());","var l = roles.findAllSummaries(); if (l.isEmpty()) { throw new com.shopsphere.common.error.ApiException(com.shopsphere.common.error.ErrorCode.SERVICE_UNAVAILABLE); } return mapper.toResponses(l);"),
("M18","name replaced by code in query",REPO,"r.id, r.code, r.name, r.description,","r.id, r.code, r.code, r.description,"),
]
only=sys.argv[1:]
out=open(SP+"/ev/mutation-results.txt","a")
for mid,desc,f,old,new in M:
    if only and mid not in only: continue
    # restore
    subprocess.run(["rsync","-a","--exclude","target",J+"/src/",W+"/src/"],check=True)
    edits=[(f,old,new)] if f else ([(REPO,"            where r.deletedAt is null\n","            \n"),(ENT,'@SQLRestriction("deleted_at IS NULL")\n',"")] if mid=="M01b" else [(SEC,".requestMatchers(ROLES_PATH).hasAuthority(ROLE_READ_AUTHORITY)",".requestMatchers(ROLES_PATH).authenticated()"),(SVC,"""@PreAuthorize("hasAuthority('role:read')")\n""","")])
    ok=True
    for ff,o,n in edits:
        p=W+"/"+ff; s=open(p).read()
        if s.count(o)!=1: print(mid,"PATCH-MISS",ff,s.count(o)); ok=False; break
        open(p,"w").write(s.replace(o,n))
    if not ok: out.write("%s|%s|PATCH-MISS\n"%(mid,desc)); out.flush(); continue
    r=subprocess.run(["sh","./mvnw","-B","-q","package","-Dmaven.test.skip=true"],cwd=W,env=env,capture_output=True,text=True)
    if r.returncode: 
        out.write("%s|%s|BUILD-FAIL|%s\n"%(mid,desc,(r.stdout+r.stderr)[-200:].replace("\n"," "))); out.flush(); print(mid,"build fail"); continue
    jar=SP+"/mut/%s.jar"%mid; shutil.copy(W+"/target/shopsphere-backend-0.0.1-SNAPSHOT.jar",jar)
    e2=dict(env,SPRING_PROFILES_ACTIVE="dev",POSTGRES_PORT="55453",POSTGRES_DB="shopsphere",JWT_SECRET="<redacted-local-dev-secret>",SERVER_PORT="18095")
    lf=open(SP+"/ev/mapp-%s.log"%mid,"w"); pr=subprocess.Popen(["java","-jar",jar],env=e2,stdout=lf,stderr=subprocess.STDOUT)
    up=False
    for i in range(40):
        time.sleep(2)
        if subprocess.run(["curl","-s","-o","/dev/null","-m","2","localhost:18095/actuator/health"]).returncode==0: up=True;break
    res="APP-NOT-UP"
    if up:
        c=subprocess.run(["python3",SP+"/s/mutchk.py"],env=dict(env,QA_PORT="18095",QA_PGC="qa43-pg"),capture_output=True,text=True)
        res=(c.stdout.strip().split("\n")[-1] if c.stdout.strip() else "ERR "+c.stderr[-200:].replace("\n"," "))
    pr.terminate(); pr.wait(); lf.close(); os.remove(jar)
    out.write("%s|%s|%s\n"%(mid,desc,res)); out.flush(); print(mid,res,flush=True)
