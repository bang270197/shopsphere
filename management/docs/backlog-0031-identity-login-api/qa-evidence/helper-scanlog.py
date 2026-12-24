import sys,re,collections
files=sys.argv[1:]
LINE=re.compile(r'^(\d{4}-\d\d-\d\dT\d\d:\d\d:\d\d\.\d{3}Z) (\w+)\s+\[([^\]]*)\] \[([^\]]*)\] (\S+) - (.*)$')
UUID=r'[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}'
forbid={'mật khẩu thử':r'StrongPass|WrongPass|Short12|Passw0rd|Password1','bcrypt':r'\$2[aby]\$','jwt':r'eyJ[A-Za-z0-9_-]{5,}','cookie':r'refresh_token|Set-Cookie|(?i:cookie:)','auth header':r'(?i:authorization|bearer )','email':r'[\w.+-]+@[\w-]+\.[\w.]+','example.com':r'example\.com','Detail: Key':r'Detail: Key|Key \(','identifier':r'\b(alice|bobby|carol|dave|erin|frank|grace|heidi|ivan|judy|kate|leon|mallory|nina|oscar|ghostuser|nobodyhere|nobody)\b','token 43':r'(?<![A-Za-z0-9_-])[A-Za-z0-9_-]{43}(?![A-Za-z0-9_-])','secret':r'CHANGE_ME|jdbc:|qapass|JWT_SECRET'}
tot=collections.Counter(); bad=[]; nolines=0; byreq=collections.defaultdict(list); n=0
for f in files:
    for raw in open(f,encoding='utf-8',errors='replace'):
        raw=raw.rstrip('\n'); n+=1
        if not raw.strip(): continue
        m=LINE.match(raw)
        if not m:
            nolines+=1
            if nolines<=12: bad.append(('khong-theo-mau',raw[:160]))
            for k,p in forbid.items():
                if re.search(p,raw): tot['raw:'+k]+=1
            continue
        ts,lv,rid,cid,lg,msg=m.groups()
        body=msg  # chỉ quét thân thông điệp (mã tương quan do client gửi nằm trong ngoặc, không phải dữ liệu nhạy cảm)
        for k,p in forbid.items():
            if re.search(p,body): tot[k]+=1; bad.append((k,raw[:200]))
        if rid!='-': byreq[rid].append((cid,lg,msg,lv))
        else:
            if cid!='system': tot['req-='-' nhưng cid!=system']+=1; bad.append(('mdc-lệch',raw[:160]))
            tot['ngoài request']+=1
print('files',files,'lines',n,'không theo mẫu',nolines)
print('request có dòng log:',len(byreq))
miss=0; multi=0; suffix_bad=0; suffix_ok=0
for rid,ls in byreq.items():
    cids={c for c,_,_,_ in ls}
    if len(cids)>1: multi+=1; bad.append(('nhiều cid',rid))
    for c,lg,msg,lv in ls:
        if (c=='system' or c=='') and not re.search(r'^(OPTIONS|GET /actuator)',msg): miss+=1; bad.append(('thiếu cid',rid))
    access=[x for x in ls if x[1].endswith('CorrelationFilter') and '->' in x[2]]
    status=re.search(r'-> (\d+)',access[0][2]).group(1) if access else None
    suff=[x for x in ls if re.search(r' userId='+UUID+r'$',x[2]) ]
    # suffix MDC nằm trong msg? mẫu LINE lấy suffix vào msg
    for x in suff:
        if x[1].endswith('AuthController') and 'Đăng nhập thành công' in x[2] and status=='200': suffix_ok+=1
        elif x[1].endswith('AuthRegistrationService') or 'thất bại' in x[2] or 'thành công userId' in x[2] or 'Đăng ký' in x[2]: pass
        else: suffix_bad+=1; bad.append(('userId MDC ngoài ca thành công',x[2][:120]))
print('request thiếu clientMessageId:',miss,'| request có >1 cid:',multi)
print('userId MDC đúng chỗ (login 200 ở AuthController):',suffix_ok,'| sai chỗ:',suffix_bad)
print('đếm mẫu cấm:',dict(tot) if tot else 'KHÔNG CÓ (0 dòng)')
for k,v in bad[:25]: print('  !',k,'|',v)
