package com.vengalarao.enterprise_order_platform.dto;

import com.vengalarao.enterprise_order_platform.entity.UserRole;

public class UserResponse {
    private Long id;
    // Database stores hashed password but we shouldn't expose it in response.
    private String email;
    private UserRole role;
    private Boolean active;

    public UserResponse() {

    }

    public UserResponse(Long id, String email, UserRole role, Boolean active) {
        this.id = id;
        this.email = email;
        this.role = role;
        this.active = active;
    }

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public String getEmail() {
        return email;
    }

    public void setEmail(String email) {
        this.email = email;
    }

    public UserRole getRole() {
        return role;
    }

    public void setRole(UserRole role) {
        this.role = role;
    }

    public Boolean getActive() {
        return active;
    }

    public void setActive(Boolean active) {
        this.active = active;
    }

}
