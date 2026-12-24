import sys,os,shutil,subprocess,re,json
exec(open('<scratch>/mutants.py').read())
workdir=sys.argv[1]; ids=sys.argv[2].split(','); out=sys.argv[3]
pristine='<scratch>/app'
for (i,d,f,o,n) in M:
    if i not in ids: continue
    p=os.path.join(workdir,f); src=os.path.join(pristine,f)
    shutil.copyfile(src,p)
    s=open(p,encoding='utf-8').read()
    if s.count(o)!=1:
        open(out,'a').write(json.dumps({'id':i,'desc':d,'result':'PATCH-FAIL','detail':f'old xuất hiện {s.count(o)} lần'},ensure_ascii=False)+'\n'); continue
    if i=='M12':
        w=os.path.join(workdir,J+'identity/service/LoginWriter.java'); ws=open(w,encoding='utf-8').read()
        ws=ws.replace('    /** Ghi {@code LOGIN_FAILED} với lý do bằng mã','    @Transactional\n    public void recordUnknown(ClientContext client) {\n        securityEvents.save(SecurityEvent.builder().userId(null).eventType(SecurityEventType.LOGIN_FAILED).result(SecurityEventResult.FAILURE).metadata(new LinkedHashMap<>(Map.of("reason","NOT_FOUND"))).build());\n    }\n\n    /** Ghi {@code LOGIN_FAILED} với lý do bằng mã',1)
        open(w,'w',encoding='utf-8').write(ws)
    open(p,'w',encoding='utf-8').write(s.replace(o,n))
    r=subprocess.run(['sh','./mvnw','-B','-o','test'],cwd=workdir,capture_output=True,text=True,timeout=900)
    log=r.stdout+r.stderr
    open(os.path.join(os.path.dirname(out),'mutlogs',i+'.log'),'w').write(log)
    fails=sorted(set(re.findall(r'\[ERROR\]\s+(?:Failures|Errors):?\s*\n?',log)))
    failed=sorted(set(re.findall(r'\[ERROR\] ([A-Za-z0-9_]+(?:Test|Tests)\.[A-Za-z0-9_]+)',log)))
    summ=re.findall(r'Tests run: (\d+), Failures: (\d+), Errors: (\d+)',log)
    last=summ[-1] if summ else None
    if 'COMPILATION ERROR' in log: res='COMPILE-ERROR'
    elif 'BUILD SUCCESS' in log: res='SURVIVED'
    else: res='KILLED'
    open(out,'a').write(json.dumps({'id':i,'desc':d,'result':res,'tests':last,'failed':failed[:6],'nfailed':len(failed)},ensure_ascii=False)+'\n')
    shutil.copyfile(src,p)
    if i=='M12': shutil.copyfile(os.path.join(pristine,J+'identity/service/LoginWriter.java'),os.path.join(workdir,J+'identity/service/LoginWriter.java'))
