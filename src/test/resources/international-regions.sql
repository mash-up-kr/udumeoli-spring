DELETE FROM region WHERE region_code IN ('JP:OSAKA', 'JP:OSAKA-PREF');
-- Future subdivision fixture: adding cities does not rewrite the existing JP country pin.
INSERT INTO region (region_code,region_name,display_name,region_level,base_year,name_eng,geo_source,country_code,parent_region_code,recordable)
VALUES ('JP:OSAKA-PREF','오사카부','오사카부','province',NULL,'Osaka Prefecture','test','JP','JP',0);
INSERT INTO region (region_code,region_name,display_name,region_level,base_year,name_eng,geo_source,country_code,parent_region_code,recordable)
VALUES ('JP:OSAKA','오사카시','오사카','city',NULL,'Osaka','test','JP','JP:OSAKA-PREF',1);
INSERT INTO trip (id,party_id,region_code,created_at) VALUES (40,10,'JP',TIMESTAMP '2026-01-04 00:00:00');
INSERT INTO trip (id,party_id,region_code,created_at) VALUES (50,10,'JP:OSAKA',TIMESTAMP '2026-01-05 00:00:00');
INSERT INTO trip (id,party_id,region_code,created_at) VALUES (60,10,'FR',TIMESTAMP '2026-01-06 00:00:00');
INSERT INTO trip_record (id,trip_id,service_user_id,keyword) VALUES (40,40,1,'FOOD');
INSERT INTO trip_record (id,trip_id,service_user_id,keyword) VALUES (50,50,2,'PHOTO');
INSERT INTO trip_record (id,trip_id,service_user_id,keyword) VALUES (60,60,1,'HEALING');
INSERT INTO trip_image (id,trip_record_id,image_id) VALUES (40,40,103);
INSERT INTO trip_image (id,trip_record_id,image_id) VALUES (50,50,104);
INSERT INTO trip_image (id,trip_record_id,image_id) VALUES (60,60,105);
INSERT INTO trip_record (id,trip_id,service_user_id,keyword) VALUES (51,50,1,'PHOTO');
INSERT INTO trip_image (id,trip_record_id,image_id) VALUES (51,51,101);
