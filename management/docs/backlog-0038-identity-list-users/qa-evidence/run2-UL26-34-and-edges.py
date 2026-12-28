exec(open(__file__.replace("run2","ul")).read())
c,h,j,_=call("keyword=a_b"); rec("UL-26a",names(j)==["a_b"],f"a_b -> {names(j)}")
c,h,j,_=call("keyword=%25"); rec("UL-26b",names(j)==[] and pg(j)["totalElements"]==0,f"% -> {names(j)} total={pg(j)['totalElements']}")
c,h,j,_=call("keyword=_"); print("  keyword=_ ->",pg(j)["totalElements"],names(j))
c,h,j,_=call("keyword=%5C"); print("  keyword=\\ ->",c,names(j))
c,h,j,_=call("keyword=back%5Cslash"); print("  keyword=back\\slash ->",c,names(j))
a=call("keyword=customer01")[2]; b=call("keyword=%20customer01%20")[2]; b2=call("keyword=+customer01+")[2]
rec("UL-27",names(a)==names(b)==["customer01"] and pg(a)==pg(b),f"{names(b)} plus-form={names(b2)}")
rec("UL-28a",True,"")
j=call("keyword=ghost01")[2]; rec("UL-28a",items(j)[0]["roles"]==["CUSTOMER"],f"ghost01 roles={items(j)[0]['roles']} (GHOST soft-deleted role excluded)")
j=call("keyword=revoked01")[2]; rec("UL-28b",items(j)[0]["roles"]==[],f"revoked01 roles={items(j)[0]['roles']}")
j=call("role=STAFF&size=100")[2]; rec("UL-28c",not({"ghost01","revoked01"}&set(names(j))),f"role=STAFF -> {names(j)}")
c,h,j,_=call("role=GHOST"); print("  role=GHOST ->",c,err(j))
j=call("role=STAFF&keyword=multi&status=DISABLED")[2]; j2=call("role=STAFF&keyword=multi&status=ACTIVE")[2]
j3=call("role=CUSTOMER&status=ACTIVE&keyword=bulk&size=10&page=1")[2]
rec("UL-29",names(j)==["multi01"] and pg(j)["totalElements"]==1 and names(j2)==[] and pg(j3)["totalElements"]==45 and pg(j3)["totalPages"]==5 and pg(j3)["hasNext"] and pg(j3)["hasPrevious"],f"{pg(j3)}")
# UL-30
seen=[];ps=[]
for p in range(3):
    j=call(f"keyword=bulk&size=20&page={p}")[2]; ps.append((len(items(j)),pg(j)["hasNext"],pg(j)["hasPrevious"],pg(j)["totalPages"])); seen+=[i["id"] for i in items(j)]
rec("UL-30",ps==[(20,True,False,3),(20,True,True,3),(5,False,True,3)] and len(set(seen))==45,f"{ps} unique={len(set(seen))}")
j0=call("size=100")[2]; 
for q in ["sort=password_hash","orderBy=username&sort=username,asc","sort=%3Bdrop%20table%20identity.users"]:
    c,h,j,_=call("size=100&"+q); print("  ",q,c,names(j)==names(j0))
c,h,j,_=call("size=100&sort=password_hash"); rec("UL-31",c==200 and names(j)==names(j0),f"{c} same order")
# SQL injection keyword
for kw in ["'%20OR%201=1%20--","%27%29%3B%20DROP%20TABLE%20identity.users%3B--"]:
    c,h,j,_=call("keyword="+kw); print("  inj",kw,c,pg(j)["totalElements"])
c,h,j,_=call("keyword=customer01&keyword=admin01"); print("  dup keyword",c,names(j) if c==200 else err(j))
c,h,j,_=call("status=ACTIVE&status=LOCKED"); print("  dup status",c,err(j) if c!=200 else pg(j)["totalElements"])
c,h,j,_=call("page=1&page=2"); print("  dup page",c,err(j) if c!=200 else pg(j)["page"])
# UL-34
c,h,j,_=call("status=LOCKED"); rec("UL-34",names(j)==["customer02"] and items(j)[0]["status"]=="LOCKED",f"{names(j)} (locked_until in the past)")
# dev points (4)
for q in ["page=2147483647","page=2147483647&size=100","page=2147483648","page=99999999999999999999","page=2147483646&size=100"]:
    c,h,j,raw=call(q); print("  P1",q,c,(pg(j),len(items(j))) if c==200 else (err(j),raw[:120]))
for q in ["keyword=%00","keyword=a%00b","keyword=%20%00"]:
    c,h,j,raw=call(q); print("  P2",q,c,err(j) if c!=200 else names(j))
for q in ["status=","status=%20","status=%20%20","role=","role=%20","keyword=","keyword=%20","status=ACTIVE%20","role=%20STAFF","status=ACTIVE%09"]:
    c,h,j,raw=call(q); print("  P3",q,c,err(j) if c!=200 else pg(j)["totalElements"])
# 403 before 400
for q in ["page=-1","size=500&status=foo","keyword=%00","page=abc"]:
    c,h,j,_=call(q,tok=CUST); print("  P4 CUST",q,c,err(j))
    c,h,j,_=call(q,tok=None); print("  P4 none",q,c,err(j))
    c,h,j,_=call(q,tok=EXPIRED); print("  P4 expired",q,c,err(j))
# long keyword
c,h,j,raw=call("keyword="+"a"*5000); print("  long kw 5000",c,pg(j)["totalElements"] if c==200 else err(j))
c,h,j,raw=call("keyword="+"a"*100000); print("  long kw 100000",c,pg(j)["totalElements"] if c==200 else (err(j),raw[:100]))
# unicode
c,h,j,raw=call("keyword=%C4%90"); print("  unicode",c)
for m in ["POST","PUT","DELETE"]:
    r=urllib.request.Request(BASE,method=m,data=b"{}" if m!="DELETE" else None); r.add_header("Authorization","Bearer "+ADMIN); r.add_header("X-Client-Message-Id",cmid()); r.add_header("Content-Type","application/json")
    try: x=urllib.request.urlopen(r); print("  ",m,x.status)
    except urllib.error.HTTPError as e: print("  method",m,e.code,e.read()[:120])
