-- 요청 ID 멱등 처리 통일: 개인 할 일·회의록 생성의 구 키 저장을 제거하고 공통 저장소(idempotency_requests)만 쓴다.
-- 구 키 행은 옮기지 않는다. 운영 전 테스트 데이터이며, 재전송 응답을 과거 형식으로 복원할 수 없다.
-- 이 마이그레이션 이후 배포 전 요청의 재전송은 중복 등록될 수 있다(테스트 데이터 한정으로 수용).
ALTER TABLE personal_todos DROP CONSTRAINT uk_personal_todos_user_id_request_id;
ALTER TABLE personal_todos DROP COLUMN request_id;
ALTER TABLE personal_todos DROP COLUMN request_hash;
DROP TABLE meeting_create_requests;
