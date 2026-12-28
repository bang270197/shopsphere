import subprocess,os,re,sys,shutil
from concurrent.futures import ThreadPoolExecutor
S="<scratchpad>"
WL=S+"/mutw"; os.makedirs(WL,exist_ok=True)
W="identity/service/UserUpdateWriter.java"; G="identity/service/LastAdminGuard.java"; R="identity/dto/UpdateUserRequest.java"; U="identity/domain/User.java"
SC="common/security/SecurityConfig.java"; C="identity/controller/UserController.java"; SV="identity/service/UserUpdateService.java"; RP="identity/repository/UserRepository.java"
def e(f,old,new): return (f,old,new)
M={
"M01 advisory lock removed":[e(G,"        users.lockAdminInvariant(LOCK_KEY);\n","")],
"M02 ADMIN count condition (==0) removed":[e(G,"users.countActiveAdminsExcluding(targetId) == 0","users.countActiveAdminsExcluding(targetId) < 0")],
"M02b guard not limited to ADMIN targets":[e(W,'\n                && roles.findEffectiveCodesByUserId(targetId).contains("ADMIN")) {',') {')],
"M02c guard fires also when target not ACTIVE":[e(W,"statusChanged && user.getStatus() == UserStatus.ACTIVE && request.status() != UserStatus.ACTIVE","statusChanged && request.status() != UserStatus.ACTIVE")],
"M03 token revocation removed":[e(W,"revokedSessions = new HashSet<>(refreshTokens.revokeActiveReturningFamilies(targetId, now)).size();","revokedSessions = 0;")],
"M03b revoke only on LOCKED (DISABLED keeps tokens)":[e(W,"if (statusChanged && request.status() != UserStatus.ACTIVE) {\n            // Cắt","if (statusChanged && request.status() == UserStatus.LOCKED) {\n            // Cắt")],
"M04a activate() no longer resets failed_login_attempts":[e(U,"        this.lockedUntil = null;\n        this.failedLoginAttempts = 0;\n    }\n\n    /** Đang trong","        this.lockedUntil = null;\n    }\n\n    /** Đang trong")],
"M04b activate() no longer clears locked_until":[e(U,"        this.status = UserStatus.ACTIVE;\n        this.lockedUntil = null;\n        this.failedLoginAttempts = 0;","        this.status = UserStatus.ACTIVE;\n        this.failedLoginAttempts = 0;")],
"M04c lock() does not clear locked_until (manual lock may auto-open)":[e(U,"        this.status = UserStatus.LOCKED;\n        this.lockedUntil = null;","        this.status = UserStatus.LOCKED;")],
"M05 atomic validation removed (valid fields applied, invalid dropped)":[e(R,"        if (!errors.isEmpty()) {\n            throw new ApiException(ErrorCode.VALIDATION_ERROR, errors);\n        }\n        return new UpdateUserRequest","        if (!errors.isEmpty() && username == null && email == null && status == null) {\n            throw new ApiException(ErrorCode.VALIDATION_ERROR, errors);\n        }\n        return new UpdateUserRequest")],
"M05b unsupported field ignored when valid field present":[e(R,"        rejectUnsupportedFields(root);\n","        try { rejectUnsupportedFields(root); } catch (ApiException ex) { if (!root.has(USERNAME) && !root.has(EMAIL) && !root.has(STATUS)) throw ex; }\n")],
"M06 self-update check removed":[e(W,"        if (actorId.equals(targetId)) {\n            throw new ApiException(ErrorCode.SELF_UPDATE_NOT_ALLOWED);\n        }\n","")],
"M07a order: self-check before 404":[e(W,"        User user = users.findByIdForUpdate(targetId).orElseThrow(() -> new ApiException(ErrorCode.USER_NOT_FOUND));\n        if (actorId.equals(targetId)) {\n            throw new ApiException(ErrorCode.SELF_UPDATE_NOT_ALLOWED);\n        }\n","        if (actorId.equals(targetId)) {\n            throw new ApiException(ErrorCode.SELF_UPDATE_NOT_ALLOWED);\n        }\n        User user = users.findByIdForUpdate(targetId).orElseThrow(() -> new ApiException(ErrorCode.USER_NOT_FOUND));\n")],
"M07b order: 400 INVALID_UUID before 403 (SecurityConfig authority dropped, @PreAuthorize remains)":[e(SC,".requestMatchers(HttpMethod.PATCH, USER_DETAIL_PATH).hasAuthority(USER_UPDATE_AUTHORITY)",".requestMatchers(HttpMethod.PATCH, USER_DETAIL_PATH).authenticated()")],
"M07c order: body parse before UUID parse":[e(C,"            UUID targetId = StrictUuid.parse(id);\n            UpdateUserRequest request = UpdateUserRequest.parse(body, objectMapper);","            UpdateUserRequest request = UpdateUserRequest.parse(body, objectMapper);\n            UUID targetId = StrictUuid.parse(id);")],
"M07d order: uniqueness 409 before self 403 / 404 (existence checks first)":[e(W,"        if (actorId.equals(targetId)) {\n            throw new ApiException(ErrorCode.SELF_UPDATE_NOT_ALLOWED);\n        }\n\n        // So sánh","        if (request.username() != null && users.existsUsernameIncludingDeletedExcluding(request.username(), targetId)) {\n            throw new ApiException(ErrorCode.USERNAME_ALREADY_EXISTS);\n        }\n        if (actorId.equals(targetId)) {\n            throw new ApiException(ErrorCode.SELF_UPDATE_NOT_ALLOWED);\n        }\n\n        // So sánh")],
"M08 no-op comparison removed for status (always 'changed')":[e(W,"request.status() != null && request.status() != user.getStatus()","request.status() != null")],
"M08b no-op comparison removed for username/email":[e(W,"request.username() != null && !request.username().equals(user.getUsername())","request.username() != null"),e(W,"request.email() != null && !request.email().equals(user.getEmail())","request.email() != null")],
"M08c no-op early return removed (falls through to save/events)":[e(W,"        if (!usernameChanged && !emailChanged && !statusChanged) {\n            return detail(user);\n        }\n","")],
"M22 @Transactional removed from writer":[e(W,"    @Transactional\n    public UserDetailResponse update","    public UserDetailResponse update")],
"M27 count includes non-ACTIVE admins (status filter removed)":[e(RP,"where u.status = 'ACTIVE' and u.deleted_at is null and u.id <> :excludeId","where u.deleted_at is null and u.id <> :excludeId")],
"M28 count includes soft-deleted admins":[e(RP,"where u.status = 'ACTIVE' and u.deleted_at is null and u.id <> :excludeId","where u.status = 'ACTIVE' and u.id <> :excludeId")],
"M29 count includes soft-deleted ADMIN role":[e(RP,"and r.deleted_at is null and r.code = 'ADMIN')","and r.code = 'ADMIN')")],
"M30 count includes revoked user_role links":[e(RP,"where ur.user_id = u.id and ur.deleted_at is null\n                            and r.deleted_at","where ur.user_id = u.id\n                            and r.deleted_at")],
"M31 count does not exclude the target":[e(RP,"where u.status = 'ACTIVE' and u.deleted_at is null and u.id <> :excludeId","where u.status = 'ACTIVE' and u.deleted_at is null")],
"M09a username regex allows '-'":[e(R,'"[A-Za-z0-9_.]{4,50}"','"[A-Za-z0-9_.\\\\-]{4,50}"')],
"M09b username min length 3":[e(R,'"[A-Za-z0-9_.]{4,50}"','"[A-Za-z0-9_.]{3,50}"')],
"M09c username allows Unicode letters/digits":[e(R,'Pattern.compile("[A-Za-z0-9_.]{4,50}")','Pattern.compile("[\\\\p{L}\\\\p{N}_.]{4,50}")')],
"M09d username max 51":[e(R,'"[A-Za-z0-9_.]{4,50}"','"[A-Za-z0-9_.]{4,51}"')],
"M10a hasAuthority(user:update) removed from SecurityConfig+@PreAuthorize":[e(SC,".requestMatchers(HttpMethod.PATCH, USER_DETAIL_PATH).hasAuthority(USER_UPDATE_AUTHORITY)",".requestMatchers(HttpMethod.PATCH, USER_DETAIL_PATH).authenticated()"),e(SV,"""@PreAuthorize("hasAuthority('user:update')")\n""","")],
"M10b hasAuthority removed from SecurityConfig only (PreAuthorize stays)":[e(SC,".requestMatchers(HttpMethod.PATCH, USER_DETAIL_PATH).hasAuthority(USER_UPDATE_AUTHORITY)",".requestMatchers(HttpMethod.PATCH, USER_DETAIL_PATH).authenticated()")],
"M10c @PreAuthorize removed only (SecurityConfig stays)":[e(SV,"""@PreAuthorize("hasAuthority('user:update')")\n""","")],
"M10d PATCH requires user:read instead of user:update":[e(SC,".requestMatchers(HttpMethod.PATCH, USER_DETAIL_PATH).hasAuthority(USER_UPDATE_AUTHORITY)",".requestMatchers(HttpMethod.PATCH, USER_DETAIL_PATH).hasAuthority(USER_READ_AUTHORITY)")],
"M11 unknown fields allowed (SUPPORTED set widened to ignore unknown)":[e(R,"        rejectUnsupportedFields(root);\n","")],
"M12 no-store removed from update":[e(C,"            UserDetailResponse data = userUpdateService.update(userId, targetId, request, clientOf(http));\n            return ResponseEntity.ok()\n                    .header(HttpHeaders.CACHE_CONTROL, CacheControl.noStore().getHeaderValue())\n","            UserDetailResponse data = userUpdateService.update(userId, targetId, request, clientOf(http));\n            return ResponseEntity.ok()\n")],
"M13 uniqueness check ignores soft-deleted (username+email) [DB index V4 may still catch]":[e(RP,"where lower(username) = lower(:username) and id <> :excludeId","where lower(username) = lower(:username) and id <> :excludeId and deleted_at is null")],
"M14 unique-violation translation removed (race backstop)":[e(W,"throw RegistrationWriter.translate(e);","throw e;")],
"M15 uniqueness not excluding self":[e(RP,"where lower(username) = lower(:username) and id <> :excludeId","where lower(username) = lower(:username)")],
"M16 audit event source missing":[e(W,'        metadata.put("source", SOURCE_ADMIN_MANUAL);\n',"")],
"M17 no event for status change":[e(W,"events.add(event(statusEvent(user.getStatus())","if (false) events.add(event(statusEvent(user.getStatus())")],
"M18 email trim removed":[e(R,"node.asText().strip()","node.asText()")],
"M19 case-insensitive no-op for username (equalsIgnoreCase)":[e(W,"!request.username().equals(user.getUsername())","!request.username().equalsIgnoreCase(user.getUsername())")],
"M20 transaction rollback: event save before flush swallowed":[e(W,"        events.forEach(securityEvents::save);","        events.forEach(ev -> { try { securityEvents.save(ev); } catch (RuntimeException ignore) { } });")],
"M21 target row lock removed (findById instead of FOR UPDATE)":[e(W,"users.findByIdForUpdate(targetId)","users.findById(targetId)")],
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
    return "%s | %s | %s%s | %s | failing: %s"%(key,name,comp,st,(summ[-1].strip() if summ else ""),fails[:10])
only=sys.argv[1:]
names=[n for n in M if not only or n.split()[0] in only]
with ThreadPoolExecutor(3) as ex:
    for line in ex.map(run,names):
        print(line,flush=True); open(S+"/ev/mutation-results.txt","a").write(line+"\n")
