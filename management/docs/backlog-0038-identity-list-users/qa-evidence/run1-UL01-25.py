exec(open(__file__.replace("run1","ul")).read())
c,h,j,raw=call("")
rec("UL-01",c==200 and j["success"] and "items" in j["data"] and "pagination" in j["data"],f"{c} keys={list(j['data'].keys())} item0={json.dumps(items(j)[0])}")
print(json.dumps(j,indent=1)[:1500])
c,h,j,_=call("",tok=None); rec("UL-02",c==401 and err(j)=="MISSING_ACCESS_TOKEN",f"{c} {err(j)}")
c,h,j,_=call("",tok="garbage"); rec("UL-03",c==401 and err(j)=="INVALID_ACCESS_TOKEN",f"{c} {err(j)}")
c2,h2,j2,_=call("",tok=jwt(["user:read"],["ADMIN"],secret=b"x"*40)); print("  wrong-sig",c2,err(j2))
c2,h2,j2,_=call("",tok=None,auth="Basic abc"); print("  Basic scheme",c2,err(j2))
c,h,j,_=call("",tok=EXPIRED); rec("UL-04",c==401 and err(j)=="ACCESS_TOKEN_EXPIRED",f"{c} {err(j)}")
c,h,j,raw=call("",tok=CUST); rec("UL-05",c==403 and err(j)=="FORBIDDEN" and "customer" not in raw and "items" not in raw,f"{c} {err(j)} body={raw[:200]}")
c,h,j,_=call(""); rec("UL-06",pg(j)["page"]==0 and pg(j)["size"]==20 and len(items(j))==20,f"page={pg(j)['page']} size={pg(j)['size']} n={len(items(j))} pag={pg(j)}")
bad=[]
for q in ["page=-1","page=abc","page=1.5","page=","page=0x1","page=%2B1","page=1e1"]:
    c,h,j,_=call(q); print("  ",q,c,err(j), j.get("error",{}).get("details") if j else None); 
    if q in ("page=-1","page=abc","page=1.5") and not(c==400 and err(j)=="VALIDATION_ERROR"): bad.append(q)
rec("UL-07",not bad,"page=-1/abc/1.5 -> 400 VALIDATION_ERROR" if not bad else str(bad))
bad=[]
for q in ["size=0","size=101","size=abc","size=-5","size=2.5"]:
    c,h,j,_=call(q); print("  ",q,c,err(j))
    if not(c==400 and err(j)=="VALIDATION_ERROR"): bad.append(q)
rec("UL-08",not bad,"size=0/101/abc -> 400" if not bad else str(bad))
c,h,j,_=call("size=100"); print("  size=100",c,len(items(j))); c,h,j,_=call("size=1"); print("  size=1",c,len(items(j)))
c,h,j,_=call("keyword=customer01"); rec("UL-09",c==200 and "customer01" in names(j),f"{names(j)}")
c,h,j,_=call("keyword=example.com&size=100"); rec("UL-10",c==200 and "customer01" in names(j),f"total={pg(j)['totalElements']}")
a=names(call("keyword=CUSTOMER01")[2]);b=names(call("keyword=Customer01")[2]);cc=names(call("keyword=customer01")[2])
rec("UL-11",a==b==cc and "customer01" in a,f"{a} {b} {cc}")
c,h,j,_=call("status=LOCKED&size=100"); rec("UL-12",c==200 and all(i["status"]=="LOCKED" for i in items(j)) and names(j)==["customer02"],f"{names(j)}")
for s in ["ACTIVE","DISABLED"]:
    c,h,j,_=call(f"status={s}&size=100"); print("  status",s,pg(j)["totalElements"],all(i["status"]==s for i in items(j)))
bad=[]
for q in ["status=FOO","status=active","status=DELETED"]:
    c,h,j,_=call(q); print("  ",q,c,err(j))
    if not(c==400 and err(j)=="VALIDATION_ERROR"): bad.append(q)
rec("UL-13",not bad,"FOO/active/DELETED -> 400" if not bad else str(bad))
c,h,j,_=call("role=STAFF&size=100"); print("  STAFF:",[(i['username'],i['roles']) for i in items(j)])
rec("UL-14",c==200 and set(names(j))=={"staff01","multi01"} and all("STAFF" in i["roles"] for i in items(j)),f"{names(j)}")
bad=[]
for q in ["role=FOO","role=staff"]:
    c,h,j,_=call(q); print("  ",q,c,err(j))
    if not(c==400 and err(j)=="VALIDATION_ERROR"): bad.append(q)
rec("UL-15",not bad,"FOO/staff -> 400" if not bad else str(bad))
c,h,j,_=call("keyword=customer99"); c2,h2,j2,_=call("size=100&keyword=%40")
allnames=[]
for p in range(0,5): allnames+=names(call(f"page={p}&size=20")[2])
rec("UL-16",names(j)==[] and pg(j)["totalElements"]==0 and "customer99" not in allnames and len(allnames)==61,f"keyword customer99 -> {names(j)}; all live={len(allnames)}")
c,h,j,_=call("keyword=multi01"); rec("UL-17",items(j)[0]["roles"]==["CUSTOMER","STAFF"],f"{items(j)[0]['roles']}")
c,h,j,_=call("keyword=norole01"); rec("UL-18",items(j)[0]["roles"]==[],f"{items(j)[0]}")
rec("UL-19",items(j)[0]["lastLoginAt"] is None and "lastLoginAt" in items(j)[0],"lastLoginAt null present")
c,h,j,raw=call("keyword=admin01"); print("  admin01 item",items(j)[0])
c,h,j,_=call("keyword=zzzznomatch"); rec("UL-20",items(j)==[] and pg(j)["totalElements"]==0 and pg(j)["totalPages"]==0 and pg(j)["hasNext"] is False and pg(j)["hasPrevious"] is False,f"{pg(j)}")
c,h,j,_=call("page=99"); rec("UL-21",c==200 and items(j)==[] and pg(j)["totalElements"]==61,f"{pg(j)}")
# UL-22
all_items=[]
for p in range(0,7):
    all_items+=items(call(f"page={p}&size=10")[2])
ids=[i["id"] for i in all_items]
same=[i for i in all_items if i["username"].startswith("same")]
sid=[i["id"] for i in same]
ordered=all(a["createdAt"]>=b["createdAt"] for a,b in zip(all_items,all_items[1:]))
tie_ok=all(not(a["createdAt"]==b["createdAt"]) or a["id"]>b["id"] for a,b in zip(all_items,all_items[1:]))
rec("UL-22",len(ids)==len(set(ids))==61 and ordered and tie_ok and len(same)==5,f"n={len(ids)} unique={len(set(ids))} ordered={ordered} tie_id_desc={tie_ok} same_ids={sid}")
c,h,j,raw=call("size=100")
bad=[w for w in ["password","hash","failed","locked_until","lockedUntil","deleted","updated","phone","fullName","full_name","audit","createdBy"] if w.lower() in raw.lower()]
keys=set().union(*[set(i.keys()) for i in items(j)])
rec("UL-23",not bad and keys=={"id","username","email","status","roles","createdAt","lastLoginAt"},f"item keys={sorted(keys)} forbidden hits={bad}")
c,h,j,_=call(""); c4,h4,j4,_=call("page=-1"); c3,h3,j3,_=call("",tok=CUST); c1,h1,j1,_=call("",tok=None); c5,h5,j5,_=call("",tok="x")
hv=[(c,h.get("Cache-Control")),(c4,h4.get("Cache-Control")),(c3,h3.get("Cache-Control")),(c1,h1.get("Cache-Control")),(c5,h5.get("Cache-Control"))]
c6,h6,j6,_=call("",hdr=False); hv.append((c6,h6.get("Cache-Control")))
print("  cache-control",hv)
rec("UL-24",all(v=="no-store" for _,v in hv[:5]),str(hv))
c,h,j,_=call("",hdr=False); rec("UL-25",c==400 and err(j)=="CLIENT_MESSAGE_ID_INVALID",f"{c} {err(j)}")
c,h,j,_=call("",hdr=False,tok=None); print("  UL-25 no hdr no token",c,err(j))
c,h,j,_=call("",extra={}) ; 
r=urllib.request.Request(BASE); r.add_header("X-Client-Message-Id","not-valid"); r.add_header("Authorization","Bearer "+ADMIN)
try: urllib.request.urlopen(r)
except urllib.error.HTTPError as e: print("  bad format cmid ->",e.code,json.loads(e.read())["error"]["code"])
