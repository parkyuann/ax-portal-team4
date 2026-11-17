-- TaskConcurrencyTest가 남긴 데이터를 지운다.
--
-- 그 테스트는 @Transactional을 쓰지 않는다. 스레드 둘이 각자 다른 트랜잭션으로
-- 들어와야 서로의 변경을 보기 때문이고, 그래서 넣은 데이터가 커밋된 채로 남는다.
-- 픽스처까지 남으면 다른 테스트 클래스가 같은 코드로 다시 넣다가 유일 제약에 걸린다.
--
-- businesses와 users에서 CASCADE로 번져 조직·영역·과정·할 일·배정·처리 기록까지
-- 함께 지워진다. audit_logs는 사업을 가리키지 않는 행도 있어 따로 적는다.
TRUNCATE TABLE businesses, users, audit_logs RESTART IDENTITY CASCADE;