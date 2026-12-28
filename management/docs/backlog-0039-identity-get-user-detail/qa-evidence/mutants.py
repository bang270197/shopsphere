import subprocess,os,re,shutil,sys
S="/private/tmp/claude-502/-Users-nguyenngocbang-Main-vibecode-shopsphere-management/4c681eef-59d7-4a13-8a9c-76e34272312d/scratchpad"
M=S+"/mut"; J=M+"/src/main/java/com/shopsphere/"
def rep(f,old,new,count=1,after=None):
    return (f,old,new,count,after)
muts={
"M1 explicit soft-delete condition dropped (findById; @SQLRestriction on User still active)":[rep("identity/service/UserDetailReader.java","users.findByIdAndDeletedAtIsNull(id)","users.findById(id)")],
"M1b soft-delete dropped AND @SQLRestriction removed from User":[rep("identity/service/UserDetailReader.java","users.findByIdAndDeletedAtIsNull(id)","users.findById(id)"),rep("identity/domain/User.java",'@SQLRestriction("deleted_at IS NULL")',"")],
"M2a roles query: revoked-link filter (ur.deletedAt) dropped (@SQLRestriction on UserRole active)":[rep("identity/repository/RoleRepository.java","and ur.userId = u.id and ur.deletedAt is null","and ur.userId = u.id")],
"M2b roles query: soft-deleted-role filter (r.deletedAt) dropped (@SQLRestriction on Role active)":[rep("identity/repository/RoleRepository.java","and r.id = ur.roleId and r.deletedAt is null","and r.id = ur.roleId")],
"M2c roles query: revoked-link filter dropped AND @SQLRestriction removed from UserRole":[rep("identity/repository/RoleRepository.java","and ur.userId = u.id and ur.deletedAt is null","and ur.userId = u.id"),rep("identity/domain/UserRole.java",'@SQLRestriction("deleted_at IS NULL")',"")],
"M2d roles query: soft-deleted-role filter dropped AND @SQLRestriction removed from Role":[rep("identity/repository/RoleRepository.java","and r.id = ur.roleId and r.deletedAt is null","and r.id = ur.roleId"),rep("identity/domain/Role.java",'@SQLRestriction("deleted_at IS NULL")',"")],
"M3 USER_NOT_FOUND 404 -> 200":[rep("common/error/ErrorCode.java",'USER_NOT_FOUND("USER_NOT_FOUND", HttpStatus.NOT_FOUND','USER_NOT_FOUND("USER_NOT_FOUND", HttpStatus.OK')],
"M4 hasAuthority removed in SecurityConfig AND @PreAuthorize removed":[rep("common/security/SecurityConfig.java",".requestMatchers(HttpMethod.GET, USER_DETAIL_PATH).hasAuthority(USER_READ_AUTHORITY)",".requestMatchers(HttpMethod.GET, USER_DETAIL_PATH).authenticated()"),rep("identity/service/UserDetailService.java","@PreAuthorize(\"hasAuthority('user:read')\")\n    public UserDetailResponse getById","public UserDetailResponse getById")],
"M5 hasAuthority removed in SecurityConfig only (@PreAuthorize remains => 403 comes after UUID check)":[rep("common/security/SecurityConfig.java",".requestMatchers(HttpMethod.GET, USER_DETAIL_PATH).hasAuthority(USER_READ_AUTHORITY)",".requestMatchers(HttpMethod.GET, USER_DETAIL_PATH).authenticated()")],
"M5b @PreAuthorize removed only (config hasAuthority remains)":[rep("identity/service/UserDetailService.java","@PreAuthorize(\"hasAuthority('user:read')\")\n    public UserDetailResponse getById","public UserDetailResponse getById")],
"M6 sensitive field exposed: extra getter getPasswordHash() serialized into body":[rep("identity/dto/UserDetailResponse.java","        Instant createdAt, Instant updatedAt, Instant lastLoginAt, Instant passwordChangedAt) {","        Instant createdAt, Instant updatedAt, Instant lastLoginAt, Instant passwordChangedAt) {\n    public String getPasswordHash() { return \"$2a$LEAK\"; }")],
"M7 Cache-Control no-store dropped from controller (Spring Security default header remains)":[rep("identity/controller/UserController.java",".header(HttpHeaders.CACHE_CONTROL, CacheControl.noStore().getHeaderValue())","",1,"UserDetailResponse data")],
"M8a StrictUuid format check removed (UUID.fromString only)":[rep("common/api/StrictUuid.java","if (value == null || !FORMAT.matcher(value).matches())","if (value == null)")],
"M8b StrictUuid trims whitespace":[rep("common/api/StrictUuid.java","public static UUID parse(String value) {","public static UUID parse(String value) {\n        if (value != null) { value = value.strip(); }")],
"M8c StrictUuid matches() -> lookingAt() (trailing junk allowed)":[rep("common/api/StrictUuid.java","FORMAT.matcher(value).matches()","FORMAT.matcher(value).lookingAt()")],
"M9 wrong authority (user:update) on detail path":[rep("common/security/SecurityConfig.java",".requestMatchers(HttpMethod.GET, USER_DETAIL_PATH).hasAuthority(USER_READ_AUTHORITY)",".requestMatchers(HttpMethod.GET, USER_DETAIL_PATH).hasAuthority(\"user:update\")")],
"M10 roles ORDER BY removed":[rep("identity/repository/RoleRepository.java","            order by r.code\n            \"\"\")\n    List<String> findEffectiveCodesByUserId","            \"\"\")\n    List<String> findEffectiveCodesByUserId")],
"M11 mapper: lastLoginAt sourced from updatedAt":[rep("identity/mapper/UserDetailMapper.java",'@Mapping(target = "lastLoginAt", source = "user.lastLoginAt")','@Mapping(target = "lastLoginAt", source = "user.updatedAt")')],
"M12 reader: status not-found check -> returns first role-less empty (404 branch removed: LOCKED/DISABLED treated as 404)":[rep("identity/service/UserDetailReader.java","User user = users.findByIdAndDeletedAtIsNull(id).orElseThrow(","User user = users.findByIdAndDeletedAtIsNull(id).filter(u -> u.getStatus() == com.shopsphere.identity.domain.UserStatus.ACTIVE).orElseThrow(")],
}
only=sys.argv[1:]
out=open(S+"/ev/mutation-results.txt","a")
for name,edits in muts.items():
    key=name.split()[0]
    if only and key not in only: continue
    # restore
    subprocess.run(["rsync","-a","--exclude","target",S+"/clean/src/","%s/src/"%M],check=True)
    ok=True
    for f,old,new,cnt,after in edits:
        p=J+f; t=open(p).read()
        i=t.find(after) if after else 0
        j=t.find(old,i)
        if j<0: ok=False; print("EDIT NOT APPLIED",name,f); break
        t=t[:j]+new+t[j+len(old):]; open(p,"w").write(t)
    if not ok: out.write(key+" EDIT-FAILED\n"); out.flush(); continue
    env=dict(os.environ,DOCKER_HOST="unix://"+os.path.expanduser("~/.kiri/run/docker.sock"))
    r=subprocess.run(["sh","./mvnw","-B","test","-Dtest=UserDetail*,StrictUuidTest,UserListSecurityTest,SecurityEnvelopeTest,UserDetailErrorCodeTest","-Dsurefire.failIfNoSpecifiedTests=false"],cwd=M,env=env,capture_output=True,text=True)
    o=r.stdout
    fails=sorted(set(re.findall(r"\[ERROR\]\s+(?:Run \d+: )?(\w+\.\w+)(?=[:\[ ])",o)))
    comp="COMPILE-ERROR" if "COMPILATION ERROR" in o else ""
    summ=re.findall(r"Tests run: \d+, Failures: \d+, Errors: \d+, Skipped: \d+\n",o)
    status="KILLED" if r.returncode!=0 else "SURVIVED"
    line="%s => %s %s %s | %s"%(name,status,comp,(summ[-1].strip() if summ else ""),fails[:12])
    print(line,flush=True); out.write(line+"\n"); out.flush()
