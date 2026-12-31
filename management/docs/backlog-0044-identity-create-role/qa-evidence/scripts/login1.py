import sys,os; sys.path.insert(0,os.path.dirname(os.path.abspath(__file__)))
os.environ["QA_PORT"]=os.environ.get("QA_PORT","18110")
from cap import *
PORT_=int(os.environ["QA_PORT"])
sfx=secrets.token_hex(3)
users={}
for k,role in [("adm","ADMIN"),("stf","STAFF"),("cus","CUSTOMER")]:
    un="qa44%s%s"%(k,sfx); s,e,i=register(un); print("register",k,s,e,i); users[k]=(un,i,role)
    if role!="CUSTOMER": sql("delete from identity.user_roles where user_id='%s'; insert into identity.user_roles(user_id,role_id) select '%s',id from identity.roles where code='%s'"%(i,i,role))
ids={}
for k in users: ids[k]=newcap(k); 
json.dump({"users":users,"caps":ids},open(os.path.join(os.path.dirname(os.path.abspath(__file__)),"..","login-state.json"),"w"))
print(ids)
