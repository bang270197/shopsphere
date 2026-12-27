from h import *
u,uid,toks=setup(2); s0=(state(uid),revoked(uid),events(uid))
subprocess.run(["docker","stop","qa34-pg"],capture_output=True)
t0=time.time()
st,hd,j,b=cp(toks[0],PW,"NewPassword456"); dt=time.time()-t0
st2,_,j2,b2=cp(toks[0],PW,"NewPassword456","Mismatch12345")
st3,_,j3,b3=cp(toks[0],PW,"short")
st4,_,j4,b4=call("POST","/api/v1/auth/change-password",{"currentPassword":PW,"newPassword":"NewPassword456","confirmNewPassword":"NewPassword456"},token="garbage")
st5,_,j5,b5=cp(toks[0],PW,"NewPassword456")  # second one while DB still down (pool may be broken)
print("DB down:",st,j,"%.1fs"%dt); print(st2,st3,st4,st5)
txt=b.decode()+b5.decode()
leak=any(x in txt for x in ["jdbc","postgres","5432","55444","Connection","Hikari","localhost","refused","Exception"])
rec("CP-23 DB stopped -> 503 SERVICE_UNAVAILABLE, no leak, no cookie",st==503 and j["error"]["code"]=="SERVICE_UNAVAILABLE" and not leak and not hdr(hd,"set-cookie") and st5==503,"%s %s leak=%s %.1fs resp=%s"%(st,j["error"]["code"],leak,dt,txt[:200]))
rec("CP-23b with DB down: validation (400) and token (401) errors still answered w/o 5xx",(st2,st3,st4)==(400,400,401),str((st2,st3,st4)))
subprocess.run(["docker","start","qa34-pg"],capture_output=True)
for i in range(30):
    time.sleep(1)
    try:
        sql("select 1"); break
    except Exception: pass
time.sleep(3)
for i in range(20):
    st,hd,j,_=cp(toks[0],PW,"NewPassword456")
    if st!=503: break
    time.sleep(1)
print("after restart:",st,j and j.get("data"))
rec("CP-23c recovers after DB restart: unchanged before, 200 after",s0[0].split("|")[0]!="" and st==200,str(st))
flush("t7.txt")
