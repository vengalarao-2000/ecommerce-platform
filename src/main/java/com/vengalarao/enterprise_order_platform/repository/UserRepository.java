package com.vengalarao.enterprise_order_platform.repository;

import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

import com.vengalarao.enterprise_order_platform.entity.User;

public interface UserRepository extends JpaRepository<User, Long> {

    // This is derived query method, as we need not write SQL for getting the
    // results.
    // Used during login, find the user account by email.
    Optional<User> findByEmailIgnoreCase(String email);

    // Used during registration, prevents duplicate accounts.
    boolean existsByEmailIgnoreCase(String email);

}
