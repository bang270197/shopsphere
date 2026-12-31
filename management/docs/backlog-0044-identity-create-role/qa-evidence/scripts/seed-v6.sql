INSERT INTO identity.users(username,email,password_hash,full_name,phone,status,updated_at) VALUES
('seed_admin','seed_admin@qa44.test','$2a$10$FAKE','Seed Admin','0900000001','ACTIVE',now()),
('seed_staff','seed_staff@qa44.test','$2a$10$FAKE','Seed Staff','0900000002','ACTIVE',now()),
('seed_cust','seed_cust@qa44.test','$2a$10$FAKE','Seed Cust','0900000003','LOCKED',now()),
('seed_gone','seed_gone@qa44.test','$2a$10$FAKE','Seed Gone','0900000004','DISABLED',now());
UPDATE identity.users SET deleted_at=now() WHERE username='seed_gone';
INSERT INTO identity.user_roles(user_id,role_id) SELECT u.id,r.id FROM identity.users u JOIN identity.roles r ON r.code=CASE u.username WHEN 'seed_admin' THEN 'ADMIN' WHEN 'seed_staff' THEN 'STAFF' ELSE 'CUSTOMER' END WHERE u.username like 'seed_%';
INSERT INTO identity.refresh_tokens(user_id,family_id,token_hash,expires_at) SELECT id,gen_random_uuid(),md5(username)||md5(username||'x'),now()+interval '7 days' FROM identity.users WHERE username like 'seed_%';
INSERT INTO identity.refresh_tokens(user_id,family_id,token_hash,expires_at,revoked_at) SELECT id,gen_random_uuid(),md5(username||'r')||md5(username||'y'),now()+interval '7 days',now() FROM identity.users WHERE username='seed_admin';
INSERT INTO identity.user_security_events(user_id,event_type,result,metadata) SELECT id,'LOGIN_SUCCESS','SUCCESS','{"k":"v"}' FROM identity.users WHERE username like 'seed_%';
