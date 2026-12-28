import sys; sys.path.insert(0,".")
from q import *
A=admin(str(uuid.uuid4())); u=mk(uname("ex")); r0=row(u)
def R(i,b,**k):
    s,h,j,t=call(P+u,"PATCH",tok=A,body=b,**k); return (i,s,err(j))
out=[]
out.append(R("1MB body",b'{"email":"a@b.test","x":"'+b"a"*1_000_000+b'"}'))
out.append(R("deep nest",b'{"email":'+b"["*5000+b"]"*5000+b'}'))
out.append(R("BOM",b'\xef\xbb\xbf{"email":"bom.q@qa40.test"}'))
out.append(R("invalid utf8",b'{"email":"a\xff@b.test"}'))
out.append(R("nul in username",b'{"username":"abc\\u0000d"}'))
out.append(R("dup key username",b'{"username":"dupk_1","username":"dupk_2"}'))
out.append(R("case-variant key Username",b'{"Username":"casekey1"}'))
out.append(R("nested object value",b'{"status":{"v":"LOCKED"}}'))
out.append(R("status array",b'{"status":["LOCKED"]}'))
out.append(R("float for username",b'{"username":1.5}'))
out.append(R("trailing garbage",b'{"email":"a@b.test"} {"x":1}'))
out.append(R("comment json",b'{"email":"c.m@qa40.test"/*x*/}'))
out.append(R("single quotes",b"{'email':'a@b.test'}"))
out.append(R("NaN",b'{"email":NaN}'))
print("\n".join(map(str,out)))
print("row unchanged:",row(u)==r0, "events",nev(u))
# method override header / query
s,h,j,t=call(P+u+"?email=q@q.test","PATCH",tok=A,body={"status":"LOCKED"},extra={"X-HTTP-Method-Override":"DELETE"}); print("query+override:",s,err(j),row(u).split("|")[2])
# path variants
for pth in [P+u+"/",P+u.upper(),P+u+"%20",P+"%2e%2e/"+u,"/api/v1/users/"+u+";x=1","/api/v1//users/"+u,"/api/v1/users/"+u+".json"]:
    s,h,j,t=call(pth,"PATCH",tok=A,body={"email":"pv.%d@qa40.test"%len(pth)}); g=call(pth,"GET",tok=A); print("path",pth[-20:],"PATCH",s,err(j),"| GET",g[0],err(g[2]))
# live token of disabled admin
ad=mk(uname("ad"),roles=("ADMIN",)); neutralize_admins([ad]); tk=admin(ad); v=mk(uname("vt"))
sql("update identity.users set status='DISABLED' where id='%s'"%ad)
s,h,j,t=patch(v,{"status":"LOCKED"},tok=tk); print("DISABLED admin's still-live token can lock another user:",s,err(j))
# perms but no admin role
s,h,j,t=patch(v,{"status":"ACTIVE"},tok=jwt(["user:update"],["CUSTOMER"])); print("CUSTOMER role with user:update perm:",s)
s,h,j,t=patch(v,{"status":"LOCKED"},tok=jwt(["user:update"],[])); print("no roles, perm only:",s)
s,h,j,t=patch(v,{"status":"ACTIVE"},tok=jwt(["USER:UPDATE"],["ADMIN"])); print("perm uppercase USER:UPDATE:",s,err(j))
s,h,j,t=patch(v,{"status":"ACTIVE"},tok=jwt(["user:update "],["ADMIN"])); print("perm with trailing space:",s,err(j))
s,h,j,t=patch(v,{"status":"ACTIVE"},tok=jwt(["user:*"],["ADMIN"])); print("perm wildcard:",s,err(j))
s,h,j,t=patch(v,{"status":"ACTIVE"},tok=jwt(["user:update"],["ADMIN"],sub="not-a-uuid")); print("sub not uuid:",s,err(j))
# GET trailing slash pre-existing behaviour
print("GET /users/{id}/ admin:",call(P+u+"/","GET",tok=A)[0], err(call(P+u+"/","GET",tok=A)[2]))
