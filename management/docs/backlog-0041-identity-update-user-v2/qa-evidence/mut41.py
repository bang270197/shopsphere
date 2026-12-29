import subprocess,os,re,sys,shutil
from concurrent.futures import ThreadPoolExecutor
S="<scratchpad>/q41"
WL=S+"/mutw"; os.makedirs(WL,exist_ok=True)
W="identity/service/UserUpdateWriter.java"; G="identity/service/LastAdminGuard.java"; R="identity/dto/UpdateUserRequest.java"; U="identity/domain/User.java"
SC="common/security/SecurityConfig.java"; C="identity/controller/UserController.java"; SV="identity/service/UserUpdateService.java"; RP="identity/repository/RefreshTokenRepository.java"; RS="identity/dto/UserUpdateResponse.java"; EC="common/error/ErrorCode.java"
def e(f,old,new): return (f,old,new)
CALL="            userUpdateService.requireUpdatable(userId, targetId);\n"
M={
"N01 requireUpdatable call removed from controller (body validated before 404/self)":[e(C,CALL,"")],
"N02 requireUpdatable: self check before 404":[e(SV,"""            if (users.findByIdAndDeletedAtIsNull(targetId).isEmpty()) {
                throw new ApiException(ErrorCode.USER_NOT_FOUND);
            }
""",""),e(SV,"""        if (actorId.equals(targetId)) {
            throw new ApiException(ErrorCode.SELF_UPDATE_NOT_ALLOWED);
        }
    }""","""        if (actorId.equals(targetId)) {
            throw new ApiException(ErrorCode.SELF_UPDATE_NOT_ALLOWED);
        }
        if (users.findByIdAndDeletedAtIsNull(targetId).isEmpty()) {
            throw new ApiException(ErrorCode.USER_NOT_FOUND);
        }
    }""")],
"N02b requireUpdatable: no self check (self-403 left to writer, after body validation)":[e(SV,"""        if (actorId.equals(targetId)) {
            throw new ApiException(ErrorCode.SELF_UPDATE_NOT_ALLOWED);
        }
    }""","    }")],
"N02c requireUpdatable: no 404 check (404 left to writer, after body validation)":[e(SV,"""            if (users.findByIdAndDeletedAtIsNull(targetId).isEmpty()) {
                throw new ApiException(ErrorCode.USER_NOT_FOUND);
            }
""","")],
"N02d requireUpdatable sees soft-deleted users (findById)":[e(SV,"users.findByIdAndDeletedAtIsNull(targetId).isEmpty()","users.findById(targetId).isEmpty()")],
"N03 revokedSessions always 0 in response (revocation still done)":[e(W,"        return mapper.toUpdateResponse(user, revokedSessions);\n    }\n\n    /** Áp","        return mapper.toUpdateResponse(user, 0);\n    }\n\n    /** Áp")],
"N04 revokedSessions counts families (distinct) not tokens":[e(W,"refreshTokens.revokeActiveReturningFamilies(targetId, now).size();","(int) refreshTokens.revokeActiveReturningFamilies(targetId, now).stream().distinct().count();")],
"N05 revokedSessions double counted":[e(W,"refreshTokens.revokeActiveReturningFamilies(targetId, now).size();","refreshTokens.revokeActiveReturningFamilies(targetId, now).size() * 2;")],
"N05b revokedSessions counted from pre-read active tokens (not what this request revoked)":[e(W,"refreshTokens.revokeActiveReturningFamilies(targetId, now).size();","refreshTokens.revokeActiveReturningFamilies(targetId, now).size() + 1;")],
"N06 response returns extra User Detail fields (createdAt added)":[e(RS,"Instant updatedAt,\n        int revokedSessions) {","Instant updatedAt,\n        int revokedSessions, Instant createdAt) {"),e("identity/mapper/UserUpdateMapper.java","    @Mapping(target = \"revokedSessions\", source = \"revokedSessions\")\n","    @Mapping(target = \"revokedSessions\", source = \"revokedSessions\")\n    @Mapping(target = \"createdAt\", source = \"user.createdAt\")\n")],
"N07 target row lock removed (findById instead of FOR UPDATE)":[e(W,"users.findByIdForUpdate(targetId)","users.findById(targetId)")],
"N08 advisory lock removed":[e(G,"        users.lockAdminInvariant(LOCK_KEY);\n","")],
"N09 token revocation removed (no revoke, rs 0)":[e(W,"revokedSessions = refreshTokens.revokeActiveReturningFamilies(targetId, now).size();","revokedSessions = 0;")],
"N10a activate() does not reset failed attempts":[e(U,"        this.lockedUntil = null;\n        this.failedLoginAttempts = 0;\n    }\n\n    /** Đang trong","        this.lockedUntil = null;\n    }\n\n    /** Đang trong")],
"N10b activate() does not clear locked_until":[e(U,"        this.status = UserStatus.ACTIVE;\n        this.lockedUntil = null;\n        this.failedLoginAttempts = 0;","        this.status = UserStatus.ACTIVE;\n        this.failedLoginAttempts = 0;")],
"N11 EMPTY_UPDATE_REQUEST back for empty body":[e(EC,"    INVALID_REQUEST(",'    EMPTY_UPDATE_REQUEST("EMPTY_UPDATE_REQUEST", HttpStatus.BAD_REQUEST, "Body rong"),\n    INVALID_REQUEST('),e(R,"|| root.isEmpty()) {\n            throw new ApiException(ErrorCode.INVALID_REQUEST);","|| root.isEmpty()) {\n            throw new ApiException(ErrorCode.EMPTY_UPDATE_REQUEST);")],
"N12a hasAuthority user:update removed (SecurityConfig + @PreAuthorize)":[e(SC,".requestMatchers(HttpMethod.PATCH, USER_DETAIL_PATH).hasAuthority(USER_UPDATE_AUTHORITY)",".requestMatchers(HttpMethod.PATCH, USER_DETAIL_PATH).authenticated()"),e(SV,"""    @PreAuthorize("hasAuthority('user:update')")\n    public void requireUpdatable""","    public void requireUpdatable"),e(SV,"""    @PreAuthorize("hasAuthority('user:update')")\n    public UserUpdateResponse update""","    public UserUpdateResponse update")],
"N12b hasAuthority removed from SecurityConfig only":[e(SC,".requestMatchers(HttpMethod.PATCH, USER_DETAIL_PATH).hasAuthority(USER_UPDATE_AUTHORITY)",".requestMatchers(HttpMethod.PATCH, USER_DETAIL_PATH).authenticated()")],
"N12c @PreAuthorize removed from requireUpdatable only":[e(SV,"""    @PreAuthorize("hasAuthority('user:update')")\n    public void requireUpdatable""","    public void requireUpdatable")],
"N12d SecurityConfig requires ADMIN role instead of permission":[e(SC,".requestMatchers(HttpMethod.PATCH, USER_DETAIL_PATH).hasAuthority(USER_UPDATE_AUTHORITY)",".requestMatchers(HttpMethod.PATCH, USER_DETAIL_PATH).hasRole(\"ADMIN\")")],
"N13 revoke also counts/revokes expired tokens (expires_at filter removed)":[e(RP," and revoked_at is null and expires_at > :now returning"," and revoked_at is null returning")],
"N14 tokens revoked also when status -> ACTIVE":[e(W,"if (statusChanged && request.status() != UserStatus.ACTIVE) {\n            // Cắt","if (statusChanged) {\n            // Cắt")],
"N15 no-op path reports 1 revoked":[e(W,"            return mapper.toUpdateResponse(user, 0);","            return mapper.toUpdateResponse(user, 1);")],
"N16 event metadata revokedSessions dropped":[e(W,'                metadata.put("revokedSessions", revokedSessions);\n',"")],
"N17 username/email-only change reports revoked count of 1":[e(W,"        int revokedSessions = 0;\n","        int revokedSessions = (usernameChanged || emailChanged) && !statusChanged ? 1 : 0;\n")],
}
TESTS="UserUpdate*,UpdateUserRequestTest,LastAdminGuardTest,UserBehaviorTest,UserDetail*,SecurityEnvelopeTest,UserListSecurityTest,IdentityEnumTest"
def run(name):
    key=name.split()[0]; d="%s/%s"%(WL,key)
    shutil.rmtree(d,ignore_errors=True); os.makedirs(d)
    subprocess.run(["rsync","-a","--exclude","target",S+"/clean/","%s/"%d],check=True)
    J=d+"/src/main/java/com/shopsphere/"
    for f,old,new in M[name]:
        p=J+f; t=open(p).read()
        if t.count(old)!=1: return key+" EDIT-FAILED count=%d %s | %s"%(t.count(old),f,old[:50])
        open(p,"w").write(t.replace(old,new))
    env=dict(os.environ,DOCKER_HOST="unix://"+os.path.expanduser("~/.kiri/run/docker.sock"),TESTCONTAINERS_RYUK_DISABLED="true")
    r=subprocess.run(["sh","./mvnw","-B","test","-Dtest="+TESTS,"-Dsurefire.failIfNoSpecifiedTests=false"],cwd=d,env=env,capture_output=True,text=True)
    o=r.stdout; open("%s/ev/mut-%s.log"%(S,key),"w").write(o)
    fails=sorted(set(re.findall(r"\[ERROR\]\s+(?:Run \d+: )?(\w+\.\w+)(?=[:\[ ])",o)))
    comp="COMPILE-ERROR " if "COMPILATION ERROR" in o else ""
    summ=re.findall(r"Tests run: \d+, Failures: \d+, Errors: \d+, Skipped: \d+\n",o)
    st="KILLED" if r.returncode!=0 else "SURVIVED"
    shutil.rmtree(d,ignore_errors=True)
    return "%s | %s | %s%s | %s | failing: %s"%(key,name,comp,st,(summ[-1].strip() if summ else ""),fails[:12])
only=sys.argv[1:]
names=[n for n in M if not only or n.split()[0] in only]
with ThreadPoolExecutor(3) as ex:
    for line in ex.map(run,names):
        print(line,flush=True); open(S+"/ev/mutation-results.txt","a").write(line+"\n")
