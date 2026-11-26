-- 외부 키를 사업 안이 아니라 시스템 전체에서 고유하게 한다(운영 측 질의응답 45번).
-- 이미 사업 사이에 같은 키가 있으면 아래 UNIQUE 추가가 실패한다. 조용히 고치지 않고 배포를 멈추게 둔다.
-- 확인: SELECT external_key, count(*) FROM courses GROUP BY external_key HAVING count(*) > 1;
ALTER TABLE courses DROP CONSTRAINT uq_courses_business_external_key;
ALTER TABLE courses ADD CONSTRAINT uq_courses_external_key UNIQUE (external_key);
