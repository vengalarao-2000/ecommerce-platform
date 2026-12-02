package com.vengalarao.enterprise_order_platform.controller;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.vengalarao.enterprise_order_platform.dto.AuthResponse;
import com.vengalarao.enterprise_order_platform.dto.LoginRequest;
import com.vengalarao.enterprise_order_platform.dto.RegisterUserRequest;
import com.vengalarao.enterprise_order_platform.dto.UserResponse;
import com.vengalarao.enterprise_order_platform.service.AuthService;

import jakarta.validation.Valid;

@RestController
@RequestMapping("/api/auth")
public class AuthController {
    private final AuthService authService;

    public AuthController(AuthService authService) {
        this.authService = authService;
    }

    @PostMapping("/register")
    public ResponseEntity<UserResponse> register(@Valid @RequestBody RegisterUserRequest request) {
        // @Valid checks validations defined in DTO against the request data passed
        // throws exceptions if any field violates.
        // RequestBody: Maps JSON request to Java request object.
        UserResponse response = authService.register(request);
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    @PostMapping("/login")
    public ResponseEntity<AuthResponse> login(
            @Valid @RequestBody LoginRequest request) {
        return ResponseEntity.ok(authService.login(request));
    }

}
