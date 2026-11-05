package com.axportal.user;

import com.axportal.user.domain.SignupApplication;
import com.axportal.user.domain.SignupApplicationStatus;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface SignupApplicationRepository extends JpaRepository<SignupApplication, Long> {

    /** AUTH08. 최신 신청 한 건 보여주기. 재신청하면 행이 늘어나므로 가장 늦은 것을 고른다. */
    Optional<SignupApplication> findFirstByUserIdOrderByAppliedAtDescIdDesc(Long userId);

    /**
     * 대기 중인 신청. 부분 유니크 인덱스가 사람당 하나임을 보장한다.
     * REJECTED로는 쓰지 않는다. 여러 건일 수 있다.
     */
    Optional<SignupApplication> findByUserIdAndStatus(Long userId, SignupApplicationStatus status);
}