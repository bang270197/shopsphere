from qa import *
ME="/api/v1/auth/me"
def show(tag,r): print(tag,r[0],(r[2] or {}).get("error",{}).get("code") if r[2] and not r[2].get("success") else "ok", r[3][:160].replace("\n"," "))
# regression
U="qa_reg01"
show("register",reg(U))
show("register dup",reg(U))
show("register weak",req("POST","/api/v1/auth/register",body={"username":"qa_reg02","email":"a@example.test","password":"x","confirmPassword":"x","fullName":"A","phone":"0901234567"}))
show("login wrong pw",login(U,"WrongPass1!"))
show("login unknown",login("nobody_zz"))
r=login(U); show("login ok",r); tok=r[2]["data"]["accessToken"]
rt=re.search(r"refresh_token=([^;]+)",r[1]["set-cookie"]).group(1)
show("me",req("GET",ME,tok))
show("logout no auth",req("POST","/api/v1/auth/logout"))
show("logout",req("POST","/api/v1/auth/logout",tok))
print("refresh tokens active:",psql(f"select count(*) from identity.refresh_tokens where user_id=(select id from identity.users where username='{U}') and revoked_at is null"))
show("me after logout (access token still valid by ADR)",req("GET",ME,tok))
# logout still works for LOCKED user
psql(f"update identity.users set status='LOCKED' where username='{U}'")
show("logout locked user",req("POST","/api/v1/auth/logout",tok))
show("me locked",req("GET",ME,tok))
show("login locked",login(U))
psql(f"update identity.users set status='ACTIVE' where username='{U}'")
for p in ("/api/v1/auth/refresh","/api/v1/users/me"):
    show("POST "+p,req("POST",p,tok,body={}))
