-- 평가 시연용 샘플 데이터 (data.sql 자동 로드).
-- BCrypt 해시는 dummy 값 — 형식만 맞춤. 본 시스템은 로그인 API가 없어 password matches 검증 미사용.

INSERT INTO users (name, email, phone, password_hash, user_type, created_at) VALUES
  ('김강사', 'inst1@example.com', '010-1111-1111',
   '$2a$10$dummyhashdummyhashdummyhashdummyhashdummyhashdummyhash55', 'INSTRUCTOR', CURRENT_TIMESTAMP),
  ('이수강', 'stu1@example.com', '010-2222-2222',
   '$2a$10$dummyhashdummyhashdummyhashdummyhashdummyhashdummyhash55', 'STUDENT', CURRENT_TIMESTAMP);

INSERT INTO courses (title, max_capacity, price, enrollment_count, instructor_id, created_at) VALUES
  ('스프링 입문', 10, 50000, 0, 1, CURRENT_TIMESTAMP),
  ('JPA 마스터하기', 20, 80000, 0, 1, CURRENT_TIMESTAMP);
