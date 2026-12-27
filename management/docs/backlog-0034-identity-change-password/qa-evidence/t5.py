from h import *
TRIG={
"CP-20 user update":("identity.users","BEFORE UPDATE","IF NEW.password_hash IS DISTINCT FROM OLD.password_hash THEN RAISE EXCEPTION 'qa34 forced user update failure'; END IF; RETURN NEW;",""),
"CP-21 token revoke":("identity.refresh_tokens","BEFORE UPDATE","IF OLD.revoked_at IS NULL AND NEW.revoked_at IS NOT NULL THEN RAISE EXCEPTION 'qa34 forced revoke failure'; END IF; RETURN NEW;",""),
"CP-22 event insert":("identity.user_security_events","BEFORE INSERT","IF NEW.event_type='PASSWORD_CHANGED' THEN RAISE EXCEPTION 'qa34 forced event failure'; END IF; RETURN NEW;",""),
}
def full(uid): return (state(uid),revoked(uid),events(uid),sql("select count(*) from identity.user_security_events where user_id='%s'"%uid))
for name,(tbl,when,body,_) in TRIG.items():
    u,uid,toks=setup(3)
    sql("create or replace function identity.qa34_fn() returns trigger language plpgsql as $$ BEGIN %s END $$"%body)
    sql("create trigger qa34_trg %s on %s for each row execute function identity.qa34_fn()"%(when,tbl))
    try:
        s0=full(uid)
        st,hd,j,b=cp(toks[0],PW,"NewPassword456")
        s1=full(uid)
        leak=any(x in b.decode() for x in ["qa34","forced","SQL","Exception","trigger","hibernate","postgres"])
        ok=st==500 and j["error"]["code"]=="INTERNAL_SERVER_ERROR" and s0==s1 and not leak and not hdr(hd,"set-cookie")
        rec(name+" -> 500, nothing changed (hash, pca, counter, sessions, events), no leak, no cookie clear",ok,"%s %s unchanged=%s leak=%s resp=%s"%(st,j["error"]["code"],s0==s1,leak,b.decode()[:160]))
    finally:
        sql("drop trigger if exists qa34_trg on %s"%tbl)
    # works again after dropping trigger: old pw still works and change works
    rec(name+" after trigger removed: old pw intact, change then succeeds",login(u,PW)[0]==200 and cp(toks[1],PW,"NewPassword456")[0]==200)
# commit-time failure: deferred constraint trigger
u,uid,toks=setup(3)
sql("create or replace function identity.qa34_fn() returns trigger language plpgsql as $$ BEGIN IF NEW.event_type='PASSWORD_CHANGED' THEN RAISE EXCEPTION 'qa34 commit-time failure'; END IF; RETURN NEW; END $$")
sql("create constraint trigger qa34_ctrg after insert on identity.user_security_events deferrable initially deferred for each row execute function identity.qa34_fn()")
try:
    s0=full(uid); st,hd,j,b=cp(toks[0],PW,"NewPassword456"); s1=full(uid)
    rec("QA-02 failure at COMMIT (deferred constraint trigger) -> not 200, nothing changed, no leak",st>=500 and s0==s1 and "qa34" not in b.decode(),"%s %s"%(st,b.decode()[:160]))
finally:
    sql("drop trigger if exists qa34_ctrg on identity.user_security_events")
sql("drop function identity.qa34_fn()")
print(sql("select count(*) from pg_trigger where tgname like 'qa34%'"))
flush("t5.txt")
