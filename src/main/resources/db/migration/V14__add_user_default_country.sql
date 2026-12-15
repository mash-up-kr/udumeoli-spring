-- 기존 사용자는 모두 한국을 기본 국가로 유지한다. 이후 가입자의 기본값도 KR이다.
ALTER TABLE service_user ADD default_country_code VARCHAR2(2) DEFAULT 'KR' NOT NULL;
