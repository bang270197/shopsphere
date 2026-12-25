exec(open('/private/tmp/claude-502/-Users-nguyenngocbang-Main-vibecode-shopsphere-management/356de89d-1673-40c1-b4e3-ef64a3f32882/scratchpad/run.py').read().split("# TC-01")[0])
u,t=mk("p",1); a=t[0][0]
o={}
for n,v in{"month13":"qa-20261325000000000","future-valid":"qa-29990101000000000","hyphen-prefix":"a-b-20261225000000000","16digits":"qa-2026122500000000"}.items():
    c,h,j,_=LO(a,cmid=v); o[n]=(c,code(j))
print(o)
chk("TC-21-extra",o["month13"]==(400,"CLIENT_MESSAGE_ID_INVALID") and o["16digits"][0]==400 and o["future-valid"][0]==200,str(o))
# 401 pre-empted by 400
c,h,j,_=req("POST","/api/v1/auth/logout",headers={"Authorization":"Bearer garbage"},cmid="bad"); chk("TC-21-order",c==400,f"bad id + bad token -> {c} {code(j)}")
# CORS preflight
c,h,j,txt=req("OPTIONS","/api/v1/auth/logout",headers={"Origin":"http://localhost:3000","Access-Control-Request-Method":"POST","Access-Control-Request-Headers":"authorization,x-client-message-id"},cmid=False)
print(c,dict(h)); chk("QA-CORS-preflight",c==200 and "authorization" in h.get("Access-Control-Allow-Headers","").lower() and h.get("Access-Control-Allow-Credentials")=="true",f"{c} ACAH={h.get('Access-Control-Allow-Headers')} ACAC={h.get('Access-Control-Allow-Credentials')} ACAO={h.get('Access-Control-Allow-Origin')}")
c,h,j,txt=req("OPTIONS","/api/v1/auth/logout",headers={"Origin":"http://evil.example","Access-Control-Request-Method":"POST"},cmid=False); chk("QA-CORS-evil-origin",h.get("Access-Control-Allow-Origin") is None,f"{c} ACAO={h.get('Access-Control-Allow-Origin')}")
# userId MDC cleanup: next anonymous request log has no userId
c,h,j,_=LO(a); 
c,h,j,_=req("GET","/actuator/health",cmid=False)
# clock: access token valid right up to expiry (exp in 2s)
c,h,j,_=LO(jwt(claims(u,exp=now+20))); chk("QA-near-expiry-valid",c==200,str(c))
print("\n".join(map(str,R)))
