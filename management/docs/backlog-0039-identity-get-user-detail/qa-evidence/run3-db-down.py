import sys; sys.path.insert(0,"/private/tmp/claude-502/-Users-nguyenngocbang-Main-vibecode-shopsphere-management/4c681eef-59d7-4a13-8a9c-76e34272312d/scratchpad")
from ud import *
C1=uid("customer01")
os.environ["DOCKER_HOST"]="unix://"+os.path.expanduser("~/.kiri/run/docker.sock")
# warm the pool
for i in range(3): call(P+C1)
subprocess.run(["docker","pause","qa39-pg"],capture_output=True)
for i in range(4):
    t0=time.time()
    try: s,h,j,t=call(P+C1); print("  paused DB call",i,"->",s,err(j),"%.1fs"%(time.time()-t0),flush=True)
    except Exception as e: print("  call",i,"exc",type(e).__name__,"%.1fs"%(time.time()-t0),flush=True)
subprocess.run(["docker","unpause","qa39-pg"],capture_output=True); time.sleep(3)
s,h,j,t=call(P+C1); print("  after unpause",s)
# stop variant: 2nd+ calls after stale connections discarded
subprocess.run(["docker","stop","qa39-pg"],capture_output=True)
for i in range(4):
    t0=time.time(); s,h,j,t=call(P+C1); print("  stopped DB call",i,"->",s,err(j),"%.1fs"%(time.time()-t0),flush=True)
subprocess.run(["docker","start","qa39-pg"],capture_output=True); time.sleep(8)
for i in range(10):
    s,h,j,t=call(P+C1)
    if s==200: break
    time.sleep(3)
print("  after restart",s)
