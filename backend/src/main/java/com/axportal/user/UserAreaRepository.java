package com.axportal.user;

import com.axportal.user.domain.UserArea;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface UserAreaRepository extends JpaRepository<UserArea, UserArea.Pk> {

    List<UserArea> findByUserId(Long userId);
    void deleteByUserId(Long userId);

}