import os
exec(open(os.environ["H"]).read())
i,c=newrole(1)
subprocess.run(["docker","stop","qa0046-pg"],capture_output=True); time.sleep(2)
t=time.time(); r=req("DELETE","/roles/"+i,T_ADMIN,timeout=90); el=time.time()-t
LOG.write(f"  [XRD-33] {r[0]} after {el:.1f}s body={r[3][:300].decode(errors='replace')}\n")
subprocess.run(["docker","start","qa0046-pg"],capture_output=True); time.sleep(6)
body=r[3].decode(errors="replace").lower()
rec("XRD-33",r[0] in (500,503) and r[2] and r[2].get("success") is False and "postgres" not in body and "hikari" not in body and "jdbc" not in body and "at com." not in body,f"DB stopped: {r[0]} {err(r[2])} after {el:.1f}s; envelope, no internals")
r2=req("DELETE","/roles/"+i,T_ADMIN,timeout=60); rec("XRD-33 recovery",r2[0]==200,f"after DB restart -> {r2[0]}")
