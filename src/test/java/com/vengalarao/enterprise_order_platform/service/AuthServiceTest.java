package com.vengalarao.enterprise_order_platform.service;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.password.PasswordEncoder;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;

import com.vengalarao.enterprise_order_platform.dto.RegisterUserRequest;
import com.vengalarao.enterprise_order_platform.dto.UserResponse;
import com.vengalarao.enterprise_order_platform.entity.Customer;
import com.vengalarao.enterprise_order_platform.entity.User;
import com.vengalarao.enterprise_order_platform.entity.UserRole;
import com.vengalarao.enterprise_order_platform.exception.UserAlreadyExistsException;
import com.vengalarao.enterprise_order_platform.repository.CustomerRepository;
import com.vengalarao.enterprise_order_platform.repository.UserRepository;

@ExtendWith(MockitoExtension.class)
public class AuthServiceTest {

    @Mock
    private UserRepository userRepository;

    @Mock
    private CustomerRepository customerRepository;

    @Mock
    private PasswordEncoder passwordEncoder;

    @Mock
    private JwtService jwtService;

    @InjectMocks
    private AuthService authService;

    @Test
    void register_shouldCreateCustomerUserSuccessfully() {
        // Arrange
        RegisterUserRequest request = new RegisterUserRequest();
        request.setEmail("john@test.com");
        request.setPassword("mypassword-123");
        request.setFirstName("John");
        request.setLastName("Test");
        request.setPhone("1234567891");

        when(userRepository.existsByEmailIgnoreCase(request.getEmail())).thenReturn(false);
        when(passwordEncoder.encode("mypassword-123")).thenReturn("encoded-password");

        when(userRepository.save(any(User.class))).thenAnswer(invocation -> {
            User user = invocation.getArgument(0);
            user.setId(1L);
            return user;
        });

        when(customerRepository.save(any(Customer.class))).thenAnswer(
                invocation -> {
                    Customer customer = invocation.getArgument(0);
                    customer.setId(1L);
                    return customer;
                });

        // Act
        UserResponse response = authService.register(request);
        assertEquals(1L, response.getId());
        assertEquals("john@test.com", response.getEmail());
        assertEquals(UserRole.CUSTOMER, response.getRole());
        assertEquals(true, response.getActive());

        // Also verify that the actual user passed into userRepository.save(..) had the
        // encoded password and correct role. We'll use ArgumentCaptor.
        // ArgumentCaptor lets you inspect exact user object passed into the repository.
        ArgumentCaptor<User> userCaptor = ArgumentCaptor.forClass(User.class);
        // default times is 1. So, we need not specify explicitly as
        // verify(userRepository, times(1)).save(..)
        verify(userRepository).save(userCaptor.capture());

        User savedUser = userCaptor.getValue();

        assertEquals("john@test.com", savedUser.getEmail());
        assertEquals("encoded-password", savedUser.getPassword());
        assertEquals(UserRole.CUSTOMER, savedUser.getRole());
        assertEquals(true, savedUser.getActive());

        ArgumentCaptor<Customer> customerCaptor = ArgumentCaptor.forClass(Customer.class);

        verify(customerRepository).save(customerCaptor.capture());

        Customer savedCustomer = customerCaptor.getValue();
        assertEquals("John", savedCustomer.getFirstName());
        assertEquals("Test", savedCustomer.getLastName());
        assertEquals("john@test.com", savedCustomer.getEmail());
        assertEquals("1234567891", savedCustomer.getPhone());
        assertNotNull(savedCustomer.getUser());
        assertEquals(1L, savedCustomer.getUser().getId()); // confirms that customer has user associated with it.

        // verify password encoder was called with your password.
        verify(passwordEncoder).encode("mypassword-123");
    }

    @Test
    void register_shouldThrowWhenEmailAlreadyExists() {
        // Arrange
        RegisterUserRequest request = new RegisterUserRequest("john@test.com", "mypassword-123", "John", "Test",
                "+15671234567");
        when(userRepository.existsByEmailIgnoreCase(request.getEmail())).thenReturn(true);

        // passwordEncoder.encode(..) never runs and userRepository.save(..) should
        // never run as well.

        // Act + Assert
        UserAlreadyExistsException exception = assertThrows(UserAlreadyExistsException.class,
                () -> authService.register(request));
        assertEquals("User with email john@test.com already exists", exception.getMessage());
        verify(userRepository, times(1)).existsByEmailIgnoreCase("john@test.com");
        verify(passwordEncoder, never()).encode(any());
        verify(userRepository, never()).save(any(User.class));
        verify(customerRepository, never()).save(any(Customer.class)); // If email already exists neither user or
                                                                       // customer must be created.
    }

}
