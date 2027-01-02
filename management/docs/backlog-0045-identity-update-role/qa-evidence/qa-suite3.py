import os
exec(open(os.environ["S"]+"/qa.py").read().replace("timeout=30","timeout=90"))
i,c=newrole()
subprocess.run(["docker","stop","qa0045-pg"],capture_output=True); time.sleep(2)
t=time.time(); r=patch(i,{"name":"down"}); el=time.time()-t
rec("XRU-29",r[0] in(500,503) and r[2] and r[2].get("success") is False and b"jdbc" not in r[3].lower() and b"postgres" not in r[3].lower() and b"Exception" not in r[3],f"{r[0]} {err(r[2])} after {el:.1f}s body={r[3][:200]}")
subprocess.run(["docker","start","qa0045-pg"],capture_output=True); time.sleep(10)
r=patch(i,{"name":"back"}); rec("XRU-29 recovery",r[0]==200,f"{r[0]} after DB restart")
