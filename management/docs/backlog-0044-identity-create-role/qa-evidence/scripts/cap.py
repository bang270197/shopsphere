import sys,os; sys.path.insert(0,os.path.dirname(os.path.abspath(__file__)))
from q import *
PORT_=int(os.environ.get("QA_PORT","18094"))
EV=os.path.join(os.path.dirname(os.path.abspath(__file__)),"..","ev")
def newcap(tag):
    s,h,j,t=call("/api/v1/auth/captcha","POST",tok="",port=PORT_)
    d=j["data"]; open(os.path.join(EV,"cap_%s.png"%tag),"wb").write(base64.b64decode(d["image"].split(",",1)[1])); return d["captchaId"]
def register(un):
    s,h,j,t=call("/api/v1/auth/register","POST",tok="",port=PORT_,body={"username":un,"email":un+"@qa43.test","password":"Qa43Test@2026x","confirmPassword":"Qa43Test@2026x","fullName":"Qa Fortythree","phone":"0912345678"})
    return s,err(j),(j or {}).get("data",{}).get("id")
def login(un,cid,ans,pw="Qa43Test@2026x"):
    s,h,j,t=call("/api/v1/auth/login","POST",tok="",port=PORT_,body={"identifier":un,"password":pw,"captchaId":cid,"captchaAnswer":ans})
    return s,err(j),(j or {}).get("data",{}).get("accessToken")
def claims(tok):
    p=tok.split(".")[1]; p+="="*(-len(p)%4); return json.loads(base64.urlsafe_b64decode(p))
