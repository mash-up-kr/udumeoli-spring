DELETE FROM party_member;
DELETE FROM party;
DELETE FROM service_user;
INSERT INTO service_user (id, nickname, profile_image) VALUES (1, 'Alice', 1);
INSERT INTO service_user (id, nickname, profile_image) VALUES (2, 'Bob', 2);
INSERT INTO service_user (id, nickname, profile_image) VALUES (3, 'Carol', 3);
INSERT INTO service_user (id, nickname, profile_image) VALUES (4, 'Outsider', 4);
INSERT INTO service_user (id, nickname, profile_image) VALUES (5, 'No parties', 1);
INSERT INTO party (id, party_name, invite_code, owner_id, created_at)
VALUES (10, 'Older', 'old123', 2, TIMESTAMP '2026-01-01 00:00:00');
INSERT INTO party (id, party_name, invite_code, owner_id, created_at)
VALUES (20, 'Same time first', 'tie123', 1, TIMESTAMP '2026-01-01 00:00:00');
INSERT INTO party (id, party_name, invite_code, owner_id, created_at)
VALUES (30, 'Same time last', 'new123', 3, TIMESTAMP '2026-01-01 00:00:00');
INSERT INTO party (id, party_name, invite_code, owner_id) VALUES (40, 'Unrelated', 'out123', 4);
INSERT INTO party_member (id, party_id, service_user_id, created_at) VALUES (10, 10, 2, TIMESTAMP '2026-01-01 00:00:00');
INSERT INTO party_member (id, party_id, service_user_id, created_at) VALUES (11, 10, 1, TIMESTAMP '2026-01-01 00:00:00');
INSERT INTO party_member (id, party_id, service_user_id, created_at) VALUES (12, 10, 3, TIMESTAMP '2026-01-01 00:00:00');
INSERT INTO party_member (id, party_id, service_user_id, created_at) VALUES (13, 10, 888, TIMESTAMP '2026-01-01 00:00:00');
INSERT INTO party_member (id, party_id, service_user_id, created_at) VALUES (21, 20, 1, TIMESTAMP '2026-03-01 00:00:00');
INSERT INTO party_member (id, party_id, service_user_id, created_at) VALUES (22, 20, 2, TIMESTAMP '2026-03-01 00:00:00');
INSERT INTO party_member (id, party_id, service_user_id, created_at) VALUES (30, 30, 3, TIMESTAMP '2026-02-01 00:00:00');
INSERT INTO party_member (id, party_id, service_user_id, created_at) VALUES (31, 30, 1, TIMESTAMP '2026-03-01 00:00:00');
INSERT INTO party_member (id, party_id, service_user_id) VALUES (40, 40, 4);
INSERT INTO party_member (id, party_id, service_user_id) VALUES (41, 40, 999);
INSERT INTO party_member (id, party_id, service_user_id) VALUES (99, 999, 1);
