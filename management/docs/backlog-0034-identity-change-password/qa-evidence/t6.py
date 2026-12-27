import os; os.environ["QPORT"]="18095"
from h import *
u,uid,toks=setup(2)
st,hd,j=login(u); ck=hdr(hd,"set-cookie")[0]; print("login cookie:",ck)
st,hd,j,_=cp(toks[0],PW,"NewPassword456"); c=hdr(hd,"set-cookie")
print(c)
rec("CP-01f Secure app: Set-Cookie clear has Secure, HttpOnly, Path, SameSite=Lax, Max-Age=0, same attrs as login",st==200 and len(c)==1 and "Secure" in c[0] and "HttpOnly" in c[0] and "Max-Age=0" in c[0] and "Path=/api/v1/auth" in c[0] and "SameSite=Lax" in c[0] and "Domain" not in c[0] and c[0].startswith("refresh_token=;"),c[0])
rec("login cookie attrs consistent (Secure,HttpOnly,Path,SameSite)",all(x in ck for x in ["Secure","HttpOnly","Path=/api/v1/auth","SameSite=Lax"]),ck[:60]+"...")
flush("t6.txt")
