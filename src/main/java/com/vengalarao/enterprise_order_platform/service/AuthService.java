package com.vengalarao.enterprise_order_platform.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.vengalarao.enterprise_order_platform.dto.AuthResponse;
import com.vengalarao.enterprise_order_platform.dto.LoginRequest;
import com.vengalarao.enterprise_order_platform.dto.RegisterUserRequest;
import com.vengalarao.enterprise_order_platform.dto.UserResponse;
import com.vengalarao.enterprise_order_platform.entity.Customer;
import com.vengalarao.enterprise_order_platform.entity.User;
import com.vengalarao.enterprise_order_platform.entity.UserRole;
import com.vengalarao.enterprise_order_platform.exception.InvalidCredentialsException;
import com.vengalarao.enterprise_order_platform.exception.UserAlreadyExistsException;
import com.vengalarao.enterprise_order_platform.exception.UserInactiveException;
import com.vengalarao.enterprise_order_platform.repository.CustomerRepository;
import com.vengalarao.enterprise_order_platform.repository.UserRepository;

@Service
public class AuthService {
    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;
    private final CustomerRepository customerRepository;

    private static final Logger log = LoggerFactory.getLogger(AuthService.class);

    // Constructor injection: Injects required dependencies
    public AuthService(UserRepository userRepository, PasswordEncoder passwordEncoder, JwtService jwtService,
            CustomerRepository customerRepository) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.jwtService = jwtService;
        this.customerRepository = customerRepository;
    }

    @Transactional
    public UserResponse register(RegisterUserRequest request) {
        if (userRepository.existsByEmailIgnoreCase(request.getEmail())) {
            // throw UserAlreadyExistsException
            throw new UserAlreadyExistsException("User with email " + request.getEmail() + " already exists");
        }

        log.info(
                "Registering customer account for email {}",
                request.getEmail());

        // Generate encoded password
        String encodedPassword = passwordEncoder.encode(request.getPassword());

        // Create User entity
        User user = new User();
        user.setActive(true);
        user.setEmail(request.getEmail());
        user.setPassword(encodedPassword);
        // Since public registration shouldn't allow ADMIN from a request, we default
        // this to customer.
        user.setRole(UserRole.CUSTOMER);
        // Saving User first, as we need the user object to get an id and this happens
        // only after it is stored in the DB.
        User savedUser = userRepository.save(user);

        Customer customer = new Customer();
        customer.setFirstName(request.getFirstName());
        customer.setLastName(request.getLastName());
        customer.setPhone(request.getPhone());
        // Set user associated with this customer.
        customer.setUser(savedUser);

        Customer savedCustomer = customerRepository.save(customer);

        log.info(
                "Customer account created successfully. userId={}, customerId={}",
                savedUser.getId(),
                savedCustomer.getId());

        // Map to UserResponse
        return mapToResponse(savedUser);
    }

    public AuthResponse login(LoginRequest request) {
        // For security reasons use the same error message when email doesn't exist or
        // password is wrong. This prevents releasing information on if the account is
        // present or not.
        User user = userRepository.findByEmailIgnoreCase(request.getEmail())
                .orElseThrow(() -> new InvalidCredentialsException("Invalid email or password"));

        // Check if user is active
        if (!Boolean.TRUE.equals(user.getActive())) {
            throw new UserInactiveException("User account is inactive");
        }

        // Compare stored password vs input password in request
        if (!passwordEncoder.matches(request.getPassword(), user.getPassword())) {
            throw new InvalidCredentialsException("Invalid email or password");
        }

        // Generate a token once the password check passed.
        String token = jwtService.generateToken(user);

        return new AuthResponse(token, "Bearer", mapToResponse(user));
    }

    private UserResponse mapToResponse(User user) {
        return new UserResponse(user.getId(), user.getEmail(), user.getRole(), user.getActive());
    }
}
