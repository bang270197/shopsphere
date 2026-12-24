import sys,os,shutil,subprocess,re,json
P='<scratch>/'
J='src/main/java/com/shopsphere/identity/'
R=[ # (id, desc, [(file, old, new)])
('M38c','role xóa mềm vẫn vào token (bỏ lọc ở truy vấn roles VÀ @SQLRestriction của Role)',[(J+'repository/RoleRepository.java','and r.id = ur.roleId and r.deletedAt is null','and r.id = ur.roleId'),(J+'domain/Role.java','@SQLRestriction("deleted_at IS NULL")\n','')]),
('M39c','user_role xóa mềm vẫn vào token (bỏ lọc ở truy vấn VÀ @SQLRestriction của UserRole)',[(J+'repository/RoleRepository.java','and ur.userId = u.id and ur.deletedAt is null','and ur.userId = u.id'),(J+'domain/UserRole.java','@SQLRestriction("deleted_at IS NULL")\n','')]),
('M53','permission xóa mềm vẫn vào token (bỏ lọc ở truy vấn perms VÀ @SQLRestriction của Permission)',[(J+'repository/PermissionRepository.java','and p.id = rp.permissionId and p.deletedAt is null','and p.id = rp.permissionId'),(J+'domain/Permission.java','@SQLRestriction("deleted_at IS NULL")\n','')]),
('M54','role_permission xóa mềm vẫn vào token (bỏ lọc ở truy vấn perms VÀ @SQLRestriction của RolePermission)',[(J+'repository/PermissionRepository.java','and rp.roleId = r.id and rp.deletedAt is null','and rp.roleId = r.id'),(J+'domain/RolePermission.java','@SQLRestriction("deleted_at IS NULL")\n','')]),
('M55','roles lấy cả role của user_role xóa mềm: bỏ ur.deletedAt ở truy vấn PERMS và UserRole restriction',[(J+'repository/PermissionRepository.java','and ur.userId = u.id and ur.deletedAt is null','and ur.userId = u.id'),(J+'domain/UserRole.java','@SQLRestriction("deleted_at IS NULL")\n','')]),
('M56','BCrypt giả: so với chuỗi cố định thay vì chạy matches (bỏ lời gọi nhưng giữ dòng)',[(J+'service/AuthLoginService.java','passwordEncoder.matches(request.password(), dummyHash); // chỉ để cân bằng thời gian; kết quả bỏ đi','/* bỏ */')]),
]
workdir=sys.argv[1]; ids=sys.argv[2].split(','); out=sys.argv[3]
for (i,d,patches) in R:
    if i not in ids: continue
    ok=True
    for (f,o,n) in patches:
        p=os.path.join(workdir,f); s=open(p,encoding='utf-8').read()
        if s.count(o)!=1: ok=False; open(out,'a').write(json.dumps({'id':i,'desc':d,'result':'PATCH-FAIL','detail':f'{f}: {s.count(o)}'},ensure_ascii=False)+'\n'); break
        open(p,'w',encoding='utf-8').write(s.replace(o,n))
    if ok:
        r=subprocess.run(['sh','./mvnw','-B','-o','test'],cwd=workdir,capture_output=True,text=True,timeout=900); log=r.stdout+r.stderr
        open(P+'mutlogs/'+i+'.log','w').write(log)
        summ=re.findall(r'Tests run: (\d+), Failures: (\d+), Errors: (\d+)',log); last=summ[-1] if summ else None
        res='COMPILE-ERROR' if 'COMPILATION ERROR' in log else ('SURVIVED' if 'BUILD SUCCESS' in log else 'KILLED')
        open(out,'a').write(json.dumps({'id':i,'desc':d,'result':res,'tests':last},ensure_ascii=False)+'\n')
    for (f,o,n) in patches: shutil.copyfile(P+'app/'+f,os.path.join(workdir,f))
