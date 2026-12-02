package com.vengalarao.enterprise_order_platform.integration;

import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import com.vengalarao.enterprise_order_platform.dto.RegisterUserRequest;
import com.vengalarao.enterprise_order_platform.entity.Customer;
import com.vengalarao.enterprise_order_platform.entity.User;
import com.vengalarao.enterprise_order_platform.entity.UserRole;
import com.vengalarao.enterprise_order_platform.repository.CustomerRepository;
import com.vengalarao.enterprise_order_platform.repository.UserRepository;
import tools.jackson.databind.ObjectMapper;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
public class AuthIntegrationTest {
        @Autowired
        private MockMvc mockMvc;

        @Autowired
        private ObjectMapper objectMapper;

        @Autowired
        private UserRepository userRepository;

        @Autowired
        private CustomerRepository customerRepository;

        @Autowired
        private PasswordEncoder passwordEncoder;

        @BeforeEach
        void setUp() {
                // delete child rows before parent rows. Order matters as customers.user_id
                // references users.id
                customerRepository.deleteAll();
                userRepository.deleteAll();
        }

        @Test
        void register_shouldPersistUserWithEncodedPassword() throws Exception {
                // Arrange
                RegisterUserRequest request = new RegisterUserRequest("john@test.com", "mypassword-123", "John", "Test",
                                "1234567890");
                // call the endpoint to trigger complete registration flow
                mockMvc.perform(
                                post("/api/auth/register")
                                                .contentType(MediaType.APPLICATION_JSON)
                                                .content(objectMapper.writeValueAsString(request)))
                                .andExpect(status().isCreated())
                                .andExpect(jsonPath("$.email").value("john@test.com"))
                                .andExpect(jsonPath("$.active").value(true))
                                .andExpect(jsonPath("$.role").value(UserRole.CUSTOMER.name()));

                // Verify the stored password in H2 is encoded not plain text.
                User savedUser = userRepository.findByEmailIgnoreCase(request.getEmail()).orElseThrow();
                assertEquals("john@test.com", savedUser.getEmail());
                assertEquals(UserRole.CUSTOMER, savedUser.getRole());
                // check if savedPassword is NOT plain text that we passed, even bettern
                // approach is to inject the PasswordEncoder and match
                assertNotEquals(request.getPassword(), savedUser.getPassword());
                assertTrue(savedUser.getActive());

                Customer customer = customerRepository
                                .findByUserEmailIgnoreCase("john@test.com")
                                .orElseThrow();

                assertEquals("John", customer.getFirstName());
                assertEquals("Test", customer.getLastName());
                assertEquals("1234567890", customer.getPhone());
                assertEquals("john@test.com", customer.getEmail());

                assertNotNull(customer.getUser());
                assertEquals(savedUser.getId(), customer.getUser().getId());
                // Use passwordEncoder to validate the stored password.
                assertTrue(passwordEncoder.matches(request.getPassword(), savedUser.getPassword()));

        }

        @Test
        void register_shouldReturnConflictWhenEmailAlreadyExists() throws Exception {
                RegisterUserRequest request = new RegisterUserRequest("john@test.com", "mypassword-123", "John", "Test",
                                "1234567890");

                // First user creation should return 201 CREATED.
                mockMvc.perform(
                                post("/api/auth/register")
                                                .contentType(MediaType.APPLICATION_JSON)
                                                .content(objectMapper.writeValueAsString(request)))
                                .andExpect(status().isCreated());

                // Register the same user again this should return 409 CONFLICT.
                mockMvc.perform(
                                post("/api/auth/register")
                                                .contentType(MediaType.APPLICATION_JSON)
                                                .content(objectMapper.writeValueAsString(request)))
                                .andExpect(status().isConflict())
                                .andExpect(jsonPath("$.message").value("User with email john@test.com already exists"))
                                .andExpect(jsonPath("$.status").value(409));

                // ensure the duplicate request didn't create a record in users and customers
                // table.
                assertEquals(1, userRepository.count());
                assertEquals(1, customerRepository.count());
        }

}
