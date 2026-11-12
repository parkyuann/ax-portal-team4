package com.axportal.user;

import com.axportal.user.domain.UserRole;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;

public interface UserRoleRepository extends JpaRepository<UserRole, Long> {

    List<UserRole> findByUserId(Long userId);

    /** 목록 조립용. 사용자마다 조회하지 않도록 한 번에 읽는다. */
    List<UserRole> findByUserIdIn(Collection<Long> userIds);

    void deleteByUserId(Long userId);
}