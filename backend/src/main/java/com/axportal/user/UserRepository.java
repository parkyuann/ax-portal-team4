package com.axportal.user;

import com.axportal.user.domain.AuthProviderType;
import com.axportal.user.domain.User;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface UserRepository extends JpaRepository<User, Long> {

    /** 사람 식별은 (provider, providerId). 이메일 변경에 영향받지 않음. */
    Optional<User> findByProviderAndProviderId(AuthProviderType provider, String providerId);

    Optional<User> findByEmail(String email);
}