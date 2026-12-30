import sys,os; sys.path.insert(0,os.path.dirname(os.path.abspath(__file__)))
from q import *
import base64
def newcap(tag):
    s,h,j,t=call("/api/v1/auth/captcha","POST",tok="",body=None)
    d=j["data"]; open(os.path.join(os.path.dirname(os.path.abspath(__file__)),"..","ev","cap_%s.png"%tag),"wb").write(base64.b64decode(d["image"].split(",",1)[1])); return d["captchaId"]
def register(un):
    s,h,j,t=call("/api/v1/auth/register","POST",tok="",body={"username":un,"email":un+"@qa42.test","password":"Qa42Test@2026x","confirmPassword":"Qa42Test@2026x","fullName":"Qa Fortytwo","phone":"0912345678"})
    return s,err(j),(j or {}).get("data",{}).get("id")
def login(un,cid,ans,pw="Qa42Test@2026x"):
    s,h,j,t=call("/api/v1/auth/login","POST",tok="",body={"identifier":un,"password":pw,"captchaId":cid,"captchaAnswer":ans})
    return s,err(j),(j or {}).get("error",{}).get("message"),h.get("set-cookie","")[:20],(j or {}).get("data",{}).get("accessToken")
