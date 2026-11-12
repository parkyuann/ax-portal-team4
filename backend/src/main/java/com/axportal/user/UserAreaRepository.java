package com.axportal.user;

import com.axportal.user.domain.UserArea;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;

public interface UserAreaRepository extends JpaRepository<UserArea, UserArea.Pk> {

    List<UserArea> findByUserId(Long userId);

    /** 목록 조립용. 사용자마다 조회하지 않도록 한 번에 읽는다. */
    List<UserArea> findByUserIdIn(Collection<Long> userIds);

    void deleteByUserId(Long userId);
}