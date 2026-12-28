import sys; sys.path.insert(0,sys.argv[1])
from h import *
import urllib.parse as up
Q=lambda s: "keyword="+up.quote(s)
k100="a"*100; k101="a"*101
c,h,j,b=call(Q(k100)); rec("UL-35a",c==200 and pg(j)["totalElements"]==0,f"100 chars -> {c}")
c,h,j,b=call(Q("  "+k100+"  ")); rec("UL-35b",c==200,f"100 + spaces -> {c}")
# 100 with a match: username customer01 padded? use 'customer01'+... no match; test exact-100 existing value
c,h,j,b=call(Q(" customer01 ")); rec("UL-35c",c==200 and names(j)==["customer01"],f"trim still works {names(j)}")
# code point count: 100 supplementary-plane chars (4 bytes UTF-8 / 2 UTF-16 units)
cp100="\U0001F600"*100; cp101="\U0001F600"*101
c,h,j,b=call(Q(cp100)); rec("UL-35d",c==200,f"100 code points (200 UTF-16 units) -> {c}")
c,h,j,b=call(Q(cp101)); rec("UL-36d",c==400,f"101 code points -> {c}")
for lab,k in (("101",k101),("101+spaces","  "+k101+"  "),("101 mixed","\t"+k101)):
    c,h,j,b=call(Q(k))
    d=j["error"].get("details") if j else None
    ok=c==400 and err(j)=="VALIDATION_ERROR" and "keyword" in json.dumps(d) and "aaaaaaaaaa" not in b
    rec("UL-36 "+lab,ok,f"{c} {err(j)} details={json.dumps(d)} echo={'aaaaaaaaaa' in b}")
c,h,j,b=call(Q("a"*5000)); rec("UL-36e",c==400,f"5000 chars -> {c}")
# 100000
try:
    c,h,j,b=call(Q("a"*100000)); print("UL-37 observed",c,b[:80].replace("\n"," "))
except Exception as e: print("UL-37 exception",repr(e)[:200])
for q in ("status=","role=","keyword=","status=%20&role=%20&keyword=%20","status=%20%09&role=&keyword=%20%20%20"):
    c,h,j,b=call(q); rec("UL-38 "+q,c==200 and pg(j)["totalElements"]==61,f"{c} total={pg(j)['totalElements'] if j and 'data' in j else None}")
# regression
CU=CUST
for q in ("page=-1","size=500&status=foo","keyword="+"a"*101):
    c,h,j,b=call(q,tok=CU); rec("REG 403-before-400 "+q[:20],c==403,f"{c}")
c,h,j,b=call("",tok=None); rec("REG 401",c==401 and err(j)=="MISSING_ACCESS_TOKEN",f"{c} {err(j)}")
c,h,j,b=call("keyword="+"a"*101,tok=None); rec("REG 401 before 400",c==401,f"{c}")
c,h,j,b=call("",tok=EXPIRED); rec("REG expired",c==401 and err(j)=="ACCESS_TOKEN_EXPIRED",f"{c} {err(j)}")
c,h,j,b=call("",hdr=False); rec("REG no cmid",c==400 and err(j)=="CLIENT_MESSAGE_ID_INVALID",f"{c} {err(j)}")
c,h,j,b=call(""); p=pg(j); rec("REG default page",c==200 and p["totalElements"]==61 and p["totalPages"]==4 and len(items(j))==20,f"{c} {p}")
c,h,j,b=call("page=99"); rec("REG beyond",c==200 and items(j)==[],f"{c}")
c,h,j,b=call("size=101"); rec("REG size101",c==400,f"{c}")
c,h,j,b=call("page=abc"); rec("REG pageabc",c==400,f"{c}")
ids=[]
for p_ in range(7):
    c,h,j,b=call(f"size=10&page={p_}"); ids+= [i["id"] for i in items(j)]
rec("REG paging 61 unique",len(ids)==61 and len(set(ids))==61,f"{len(ids)}/{len(set(ids))}")
c,h,j,b=call("status=LOCKED"); rec("REG status",names(j)==["customer02"],str(names(j)))
c,h,j,b=call("status=active"); rec("REG status case",c==400,f"{c}")
c,h,j,b=call("role=STAFF"); rec("REG role",sorted(names(j))==["multi01","staff01"],str(names(j)))
c,h,j,b=call("role=FOO"); rec("REG role bad",c==400,f"{c}")
c,h,j,b=call("keyword=CUSTOMER01"); rec("REG keyword ci",names(j)==["customer01"],str(names(j)))
c,h,j,b=call("keyword=a_b"); rec("REG keyword escape",names(j)==["a_b"],str(names(j)))
c,h,j,b=call("keyword=%00"); rec("REG NUL",c==400,f"{c}")
c,h,j,b=call("role=CUSTOMER&status=ACTIVE&keyword=bulk&size=10&page=1"); rec("REG combo",c==200 and pg(j)["totalElements"]==45,str(pg(j)))
c,h,j,b=call(Q(k100)+"&page=-1"); rec("REG 100ok + page bad",c==400,f"{c}")
bad=[k for k,v in results.items() if not v[0]]
print("FAILS:",bad); print(len(results),"cases")
