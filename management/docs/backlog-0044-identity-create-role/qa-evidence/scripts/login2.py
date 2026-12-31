import sys,os; sys.path.insert(0,os.path.dirname(os.path.abspath(__file__)))
from cap import *
st=json.load(open(os.path.join(os.path.dirname(os.path.abspath(__file__)),"..","login-state.json")))
ans=dict(a.split("=") for a in sys.argv[1:])
for k,a in ans.items():
    un=st["users"][k][0]; s,e,t=login(un,st["caps"][k],a); print(k,a,s,e,"token" if t else None)
    if t:
        c=claims(t); print("  roles",c.get("roles"),"perms",len(c.get("perms",[])),"role:manage" in c.get("perms",[])); open(os.path.join(os.path.dirname(os.path.abspath(__file__)),"..","tok-%s.txt"%k),"w").write(t)
