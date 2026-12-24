import re,sys,subprocess,os
root='<repo>/'
files=[l.strip() for l in open(sys.argv[1]) if l.strip()]
extra=subprocess.run(['git','ls-files','backend/src/test/java/com/shopsphere/support'],cwd=root,capture_output=True,text=True).stdout.split()
files+= [f for f in extra if f not in files]
VI=re.compile(r'[àáảãạăằắẳẵặâầấẩẫậèéẻẽẹêềếểễệìíỉĩịòóỏõọôồốổỗộơờớởỡợùúủũụưừứửữựỳýỷỹỵđ]',re.I)
KW=('if','for','while','switch','catch','return','new','else','throw','try','do','synchronized','assert')
decl=re.compile(r'^\s*(?:@\w+(?:\([^)]*\))?\s*)*(?:(?:public|protected|private|static|final|abstract|default|synchronized|sealed|non-sealed)\s+)*(?:(class|interface|enum|record|@interface)\s+(\w+)|(?:<[^>]+>\s+)?[\w<>\[\],.? ]+?\s+(\w+)\s*\([^;]*$|(?:public|protected|private)\s+(\w+)\s*\([^;]*$)')
def added_lines(f):
    out=subprocess.run(['git','diff','-U0','--',f],cwd=root,capture_output=True,text=True).stdout
    s=set()
    for m in re.finditer(r'^@@ -\d+(?:,\d+)? \+(\d+)(?:,(\d+))? @@',out,re.M):
        a=int(m.group(1)); n=int(m.group(2) or 1); s.update(range(a,a+n))
    return s
tot=0; miss=[]; novi=[]; eng=[]
for f in files:
    p=root+f; 
    if not os.path.exists(p): continue
    tracked=subprocess.run(['git','ls-files','--error-unmatch',f],cwd=root,capture_output=True).returncode==0
    mod = added_lines(f) if tracked else None
    # nếu file đã track mà không đổi (support) -> bỏ qua bộ lọc: quét toàn bộ
    lines=open(p,encoding='utf-8').read().split('\n')
    for i,l in enumerate(lines):
        st=l.strip()
        if not st or st.startswith(('//','*','/*','@','}','import','package','return','else')): 
            continue
        if re.match(r'^(if|for|while|switch|catch|new|throw|try|do|synchronized|assert)\b',st): continue
        if '=' in st.split('(')[0] and not re.search(r'\b(class|record|enum|interface)\b',st): continue
        m=decl.match(l)
        if not m: continue
        indent=len(l)-len(l.lstrip())
        if indent>12: continue   # chỉ thành viên cấp 1 của lớp (+ lồng cấp 2 được đếm khi indent 4)
        name=m.group(2) or m.group(3) or m.group(4)
        if name in KW or name is None: continue
        if mod is not None and (i+1) not in mod and tracked and f in changed_only if False else False: pass
        if tracked and mod is not None and (i+1) not in mod and f.startswith('backend/src/main') or (tracked and mod is not None and (i+1) not in mod and 'support' not in f and f.startswith('backend/src/test')):
            continue
        # tìm javadoc phía trước (bỏ qua annotation, dòng trống không cho phép)
        j=i-1
        while j>=0 and (lines[j].strip().startswith('@') or lines[j].strip()==''): 
            if lines[j].strip()=='' : break
            j-=1
        tot+=1
        if j<0 or not lines[j].strip().endswith('*/'):
            if 'Override' in ''.join(lines[max(0,i-3):i]): continue
            miss.append((f.split('com/shopsphere/')[-1],i+1,st[:90])); continue
        k=j
        while k>=0 and '/**' not in lines[k]: k-=1
        doc=' '.join(lines[k:j+1])
        if not VI.search(doc): novi.append((f.split('com/shopsphere/')[-1],i+1,st[:70]))
print('khai báo cấp 1 được kiểm:',tot,'| thiếu Javadoc:',len(miss),'| Javadoc không có tiếng Việt (không dấu):',len(novi))
for m in miss: print('  THIẾU',m)
for m in novi: print('  KHÔNG-VI',m)
