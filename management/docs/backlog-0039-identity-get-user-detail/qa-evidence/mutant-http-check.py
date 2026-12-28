import sys; sys.path.insert(0,".")
from ud import *
O=uid("order01"); C1=uid("customer01")
res=[]
for i in range(3):
    s,h,j,t=call(P+O); res.append(j["data"]["roles"])
print("order01 roles (inserted STAFF,CUSTOMER,ADMIN):",res[0],"all-equal-sorted:",all(r==sorted(r) for r in res))
s,h,j,t=call(P+C1); print("200 cache-control:",repr(h.get("cache-control")),"pragma",h.get("pragma"),"expires",h.get("expires"))
