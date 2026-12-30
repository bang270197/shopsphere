import subprocess,os,sys,shutil,time
from concurrent.futures import ThreadPoolExecutor
S="/private/tmp/claude-502/-Users-nguyenngocbang-Main-vibecode-shopsphere-management/4c681eef-59d7-4a13-8a9c-76e34272312d/scratchpad/qa42"
W="identity/service/UserDeleteWriter.java"; SV="identity/service/UserDeleteService.java"; C="identity/controller/UserController.java"
SC="common/security/SecurityConfig.java"; RP="identity/repository/UserRepository.java"; DT="identity/dto/UserDeleteResponse.java"
def e(f,o,n): return (f,o,n)
SELF_W="        if (actorId.equals(targetId)) {\n            throw new ApiException(ErrorCode.SELF_DELETE_NOT_ALLOWED);\n        }\n"
SELF_SV="        if (actorId.equals(targetId)) {\n            throw new ApiException(ErrorCode.SELF_DELETE_NOT_ALLOWED);\n        }\n"
FIND_SV="""            if (users.findByIdAndDeletedAtIsNull(targetId).isEmpty()) {
                throw new ApiException(ErrorCode.USER_NOT_FOUND);
            }
"""
SQLU="update identity.users set deleted_at = :now, updated_at = :now where id = :id and deleted_at is null"
M={
"D01a self-check removed from writer only (service pre-check remains)":[e(W,SELF_W,"")],
"D01b self-check removed everywhere":[e(W,SELF_W,""),e(SV,SELF_SV,"")],
"D02 LastAdminGuard call removed":[e(W,"            lastAdminGuard.requireAnotherActiveAdmin(targetId);\n","")],
"D03 order: self (403) before 404 in requireDeletable":[e(SV,FIND_SV,"")]+[e(SV,SELF_SV,SELF_SV+FIND_SV)],
"D04 token revocation removed (rs 0, tokens stay active)":[e(W,"refreshTokens.revokeActiveReturningFamilies(targetId, now).size()","0")],
"D05 revokedSessions in response always 0 (revocation done)":[e(W,"return UserDeleteResponse.of(targetId, now, revokedSessions);","return UserDeleteResponse.of(targetId, now, 0);")],
"D06 revokedSessions double counted in response":[e(W,"return UserDeleteResponse.of(targetId, now, revokedSessions);","return UserDeleteResponse.of(targetId, now, revokedSessions * 2);")],
"D07a SecurityConfig hasAuthority(user:delete) -> authenticated (PreAuthorize remains)":[e(SC,".requestMatchers(HttpMethod.DELETE, USER_DETAIL_PATH).hasAuthority(USER_DELETE_AUTHORITY)",".requestMatchers(HttpMethod.DELETE, USER_DETAIL_PATH).authenticated()")],
"D07b @PreAuthorize removed from service (SecurityConfig remains)":[e(SV,"""    @PreAuthorize("hasAuthority('user:delete')")\n    public void requireDeletable""","    public void requireDeletable"),e(SV,"""    @PreAuthorize("hasAuthority('user:delete')")\n    public UserDeleteResponse delete""","    public UserDeleteResponse delete")],
"D07c both authority checks removed":[e(SC,".requestMatchers(HttpMethod.DELETE, USER_DETAIL_PATH).hasAuthority(USER_DELETE_AUTHORITY)",".requestMatchers(HttpMethod.DELETE, USER_DETAIL_PATH).authenticated()"),e(SV,"""    @PreAuthorize("hasAuthority('user:delete')")\n    public void requireDeletable""","    public void requireDeletable"),e(SV,"""    @PreAuthorize("hasAuthority('user:delete')")\n    public UserDeleteResponse delete""","    public UserDeleteResponse delete")],
"D07d DELETE needs user:update instead of user:delete":[e(SC,".requestMatchers(HttpMethod.DELETE, USER_DETAIL_PATH).hasAuthority(USER_DELETE_AUTHORITY)",".requestMatchers(HttpMethod.DELETE, USER_DETAIL_PATH).hasAuthority(\"user:update\")"),e(SV,"""    @PreAuthorize("hasAuthority('user:delete')")\n    public void requireDeletable""","""    @PreAuthorize("hasAuthority('user:update')")\n    public void requireDeletable"""),e(SV,"""    @PreAuthorize("hasAuthority('user:delete')")\n    public UserDeleteResponse delete""","""    @PreAuthorize("hasAuthority('user:update')")\n    public UserDeleteResponse delete""")],
"D08 deleting an already-deleted user returns 200":[e(SV,FIND_SV,""),e(W,"users.findByIdForUpdate(targetId).orElseThrow(() -> new ApiException(ErrorCode.USER_NOT_FOUND));","users.findByIdForUpdate(targetId).orElse(null);"),e(W,"UserStatus oldStatus = user.getStatus();","UserStatus oldStatus = user == null ? UserStatus.ACTIVE : user.getStatus();"),e(RP,SQLU,"update identity.users set deleted_at = :now, updated_at = :now where id = :id")],
"D09 physical DELETE instead of soft delete":[e(RP,SQLU,"delete from identity.users where id = :id and :now is not null")],
"D10 audit event not written":[e(W,"        securityEvents.save(SecurityEvent.builder()","        if (revokedSessions < 0) securityEvents.save(SecurityEvent.builder()")],
"D11 audit event written twice":[e(W,"        securityEvents.save(SecurityEvent.builder()","        for (int i = 0; i < 2; i++) securityEvents.save(SecurityEvent.builder()")],
"D12 updated_at not updated":[e(RP,SQLU,"update identity.users set deleted_at = :now where id = :id and deleted_at is null")],
"D13 response leaks username":[e(DT,"public record UserDeleteResponse(UUID id, boolean deleted, Instant deletedAt, int revokedSessions) {","public record UserDeleteResponse(UUID id, boolean deleted, Instant deletedAt, int revokedSessions, String username) {"),e(DT,"return new UserDeleteResponse(id, true, deletedAt, revokedSessions);","return new UserDeleteResponse(id, true, deletedAt, revokedSessions, \"leak\");")],
"D14 no-store header removed":[e(C,"""            return ResponseEntity.ok()
                    .header(HttpHeaders.CACHE_CONTROL, CacheControl.noStore().getHeaderValue())
                    .body(success(data).getBody());
        } finally {
            ThreadContext.remove(CorrelationKeys.MDC_USER_ID);
        }
    }

    /** Thông tin client""","""            return ResponseEntity.ok()
                    .body(success(data).getBody());
        } finally {
            ThreadContext.remove(CorrelationKeys.MDC_USER_ID);
        }
    }

    /** Thông tin client""")],
"D15 advisory lock removed from LastAdminGuard":[("identity/service/LastAdminGuard.java","        users.lockAdminInvariant(LOCK_KEY);\n","")],
"D16 target row lock removed (findById instead of FOR UPDATE)":[e(W,"users.findByIdForUpdate(targetId)","users.findById(targetId)")],
"D17 guard fires also for non-ACTIVE ADMIN target":[e(W,"if (oldStatus == UserStatus.ACTIVE && roles.findEffectiveCodesByUserId(targetId).contains(\"ADMIN\")) {","if (roles.findEffectiveCodesByUserId(targetId).contains(\"ADMIN\")) {")],
"D18 guard fires for non-ADMIN targets too":[e(W,"if (oldStatus == UserStatus.ACTIVE && roles.findEffectiveCodesByUserId(targetId).contains(\"ADMIN\")) {","if (oldStatus == UserStatus.ACTIVE) {")],
"D19 event actor/user swapped":[e(W,"                .userId(targetId)\n                .actorUserId(actorId)","                .userId(actorId)\n                .actorUserId(targetId)")],
"D20 metadata oldStatus always ACTIVE":[e(W,'metadata.put("oldStatus", oldStatus.name());','metadata.put("oldStatus", "ACTIVE");')],
"D21 @Transactional removed from writer (no atomicity)":[e(W,"    @Transactional\n    public UserDeleteResponse delete","    public UserDeleteResponse delete")],
"D22 response deleted=false":[e(DT,"return new UserDeleteResponse(id, true, deletedAt, revokedSessions);","return new UserDeleteResponse(id, false, deletedAt, revokedSessions);")],
"D23 metadata leaks email (user email put in audit)":[e(W,'metadata.put("oldStatus", oldStatus.name());','metadata.put("oldStatus", oldStatus.name());\n        metadata.put("email", user.getEmail());')],
"D24 user_roles revoked (soft-deleted) on delete":[e(RP,SQLU,SQLU.replace("where id = :id","where id = :id")),],
}
SCRIPTS={"D17 guard fires also for non-ACTIVE ADMIN target":"run1.py","D21 @Transactional removed from writer (no atomicity)":"run3.py"}
def work(k,keys):
    out=[]
    pgc="qa42m%d-pg"%k; port=55460+k; appport=18100+k; env=dict(os.environ,DOCKER_HOST="unix://"+os.path.expanduser("~/.kiri/run/docker.sock"),QA_SECRET=open(S+"/.sec").read(),QA_PGC=pgc,QA_PORT=str(appport),ROUNDS="8")
    for name in keys:
        key=name.split()[0]; d=S+"/mw_"+key
        shutil.rmtree(d,ignore_errors=True); subprocess.run(["rsync","-a","--exclude","target",S+"/clean/","%s/"%d],check=True)
        J=d+"/src/main/java/com/shopsphere/"
        for f,old,new in M[name]:
            t=open(J+f).read(); assert t.count(old)==1,(key,f,old[:50],t.count(old)); open(J+f,"w").write(t.replace(old,new))
        r=subprocess.run(["sh","./mvnw","-B","-q","-Dmaven.test.skip=true","package"],cwd=d,capture_output=True,text=True,env=env)
        jar=d+"/target/shopsphere-backend-0.0.1-SNAPSHOT.jar"
        if not os.path.exists(jar):
            line="%s | %s | BUILD FAILED %s"%(key,name,r.stdout[-300:].replace("\n"," ")); print(line,flush=True); open(S+"/ev/mutation-results.txt","a").write(line+"\n"); continue
        subprocess.run("docker rm -f %s; docker run -d --name %s -e POSTGRES_USER=shopsphere -e POSTGRES_PASSWORD=<local-dev-db-password> -e POSTGRES_DB=shopsphere -p %d:5432 postgres:16-alpine"%(pgc,pgc,port),shell=True,env=env,capture_output=True); time.sleep(7)
        penv=dict(os.environ,SPRING_PROFILES_ACTIVE="dev",POSTGRES_PORT=str(port),JWT_SECRET=env["QA_SECRET"],SERVER_PORT=str(appport))
        p=subprocess.Popen(["java","-jar",jar],env=penv,stdout=open(S+"/ev/mapp-%s.log"%key,"w"),stderr=subprocess.STDOUT); time.sleep(20)
        o=""
        for sc in SCRIPTS.get(name,"run1.py,run2.py").split(","):
            try:
                x=subprocess.run(["python3",sc],cwd=S+"/s",env=env,capture_output=True,text=True,timeout=1500); o+=x.stdout+x.stderr[-600:]
            except subprocess.TimeoutExpired: o+="FAIL TIMEOUT\n"
        p.terminate(); p.wait(); open(S+"/ev/mj-%s-output.txt"%key,"w").write(o)
        fails=[l.split("|")[0].strip()[5:] for l in o.splitlines() if l.startswith("FAIL")]
        line="%s | %s | %s | failing: %s"%(key,name,"KILLED" if fails or "Traceback" in o else "SURVIVED",fails[:8]+(["..."] if len(fails)>8 else []))
        print(line,flush=True); open(S+"/ev/mutation-results.txt","a").write(line+"\n")
        shutil.rmtree(d,ignore_errors=True)
    subprocess.run("docker rm -f %s"%pgc,shell=True,env=env,capture_output=True)
if __name__=="__main__":
    sel=[n for n in M if (len(sys.argv)<2 or n.split()[0] in sys.argv[1:]) and not n.startswith("D24")]
    nw=3; groups=[sel[i::nw] for i in range(nw)]
    with ThreadPoolExecutor(nw) as ex: list(ex.map(lambda a: work(*a),[(i,g) for i,g in enumerate(groups)]))
