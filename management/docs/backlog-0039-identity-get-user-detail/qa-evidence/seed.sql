\set ON_ERROR_STOP 1
CREATE OR REPLACE FUNCTION pg_temp.mk(u text, e text, st text, ca timestamptz, ll timestamptz, lu timestamptz) RETURNS uuid LANGUAGE sql AS $$
 INSERT INTO identity.users(username,email,password_hash,full_name,phone,status,created_at,last_login_at,locked_until,failed_login_attempts)
 VALUES(u,e,'$2a$10$FAKEHASHFAKEHASHFAKEHASHFAKEHASHFAKEHASHFAKEHASHFAKEHAS','Fake Name','0900000000',st,ca,ll,lu,3) RETURNING id $$;
CREATE OR REPLACE FUNCTION pg_temp.rl(uid uuid, rc text) RETURNS void LANGUAGE sql AS $$
 INSERT INTO identity.user_roles(user_id,role_id) SELECT uid, id FROM identity.roles WHERE code=rc AND deleted_at IS NULL $$;
SELECT pg_temp.rl(pg_temp.mk('admin01','admin01@example.com','ACTIVE','2026-12-01T00:00:00Z',now(),NULL),'ADMIN');
SELECT pg_temp.rl(pg_temp.mk('staff01','staff01@example.com','ACTIVE','2026-12-02T00:00:00Z',NULL,NULL),'STAFF');
SELECT pg_temp.rl(pg_temp.mk('customer01','customer01@example.com','ACTIVE','2026-12-03T00:00:00Z',NULL,NULL),'CUSTOMER');
SELECT pg_temp.rl(pg_temp.mk('customer02','customer02@example.com','LOCKED','2026-12-04T00:00:00Z',NULL,now()-interval '1 day'),'CUSTOMER');
-- two roles, DISABLED
DO $$ DECLARE u uuid; BEGIN
 u := pg_temp.mk('multi01','multi01@example.com','DISABLED','2026-12-05T00:00:00Z',NULL,NULL);
 PERFORM pg_temp.rl(u,'STAFF'); PERFORM pg_temp.rl(u,'CUSTOMER'); END $$;
SELECT pg_temp.mk('norole01','norole01@example.com','ACTIVE','2026-12-06T00:00:00Z',NULL,NULL);
SELECT pg_temp.rl(pg_temp.mk('a_b','a_b@example.com','ACTIVE','2026-12-07T00:00:00Z',NULL,NULL),'CUSTOMER');
SELECT pg_temp.rl(pg_temp.mk('axb','axb@example.com','ACTIVE','2026-12-07T00:00:01Z',NULL,NULL),'CUSTOMER');
-- soft deleted user matching customer
DO $$ DECLARE u uuid; BEGIN u := pg_temp.mk('customer99','customer99@example.com','ACTIVE','2026-12-08T00:00:00Z',NULL,NULL); UPDATE identity.users SET deleted_at=now() WHERE id=u; END $$;
-- ghost role soft-deleted + revoked link
INSERT INTO identity.roles(code,name,is_system,deleted_at) VALUES ('GHOST','Ghost',false,now());
DO $$ DECLARE u uuid; BEGIN
 u := pg_temp.mk('ghost01','ghost01@example.com','ACTIVE','2026-12-09T00:00:00Z',NULL,NULL);
 PERFORM pg_temp.rl(u,'CUSTOMER');
 INSERT INTO identity.user_roles(user_id,role_id) SELECT u,id FROM identity.roles WHERE code='GHOST';
 -- revoked link to STAFF
 INSERT INTO identity.user_roles(user_id,role_id,deleted_at) SELECT u,id,now() FROM identity.roles WHERE code='STAFF' AND deleted_at IS NULL;
 u := pg_temp.mk('revoked01','revoked01@example.com','ACTIVE','2026-12-10T00:00:00Z',NULL,NULL);
 INSERT INTO identity.user_roles(user_id,role_id,deleted_at) SELECT u,id,now() FROM identity.roles WHERE code='STAFF' AND deleted_at IS NULL;
END $$;
-- same createdAt trio
SELECT pg_temp.rl(pg_temp.mk('same'||i,'same'||i||'@tie.test','ACTIVE','2026-11-01T00:00:00Z',NULL,NULL),'CUSTOMER') FROM generate_series(1,5) i;
-- backslash user
SELECT pg_temp.mk('back\slash','back@bs.test','ACTIVE','2026-11-02T00:00:00Z',NULL,NULL);
-- bulk
SELECT pg_temp.rl(pg_temp.mk('bulk'||lpad(i::text,2,'0'),'bulk'||i||'@bulk.test','ACTIVE','2026-10-01T00:00:00Z'::timestamptz + (i||' minutes')::interval,NULL,NULL),'CUSTOMER') FROM generate_series(1,45) i;
SELECT count(*) FILTER (WHERE deleted_at IS NULL) live, count(*) total FROM identity.users;
