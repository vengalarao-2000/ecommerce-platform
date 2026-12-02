package com.vengalarao.enterprise_order_platform.controller;

import java.util.List;

import org.apache.catalina.connector.Response;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.vengalarao.enterprise_order_platform.dto.CreateOrderRequest;
import com.vengalarao.enterprise_order_platform.dto.OrderPageResponse;
import com.vengalarao.enterprise_order_platform.dto.OrderResponse;
import com.vengalarao.enterprise_order_platform.dto.UpdateOrderStatusRequest;
import com.vengalarao.enterprise_order_platform.service.OrderService;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;

@RestController
@Validated // in order activate param validations.
@RequestMapping("/api/orders")
public class OrderController {

    private final OrderService orderService;

    public OrderController(OrderService orderService) {
        this.orderService = orderService;
    }

    @PostMapping
    public ResponseEntity<OrderResponse> createOrder(
            @Valid @RequestBody CreateOrderRequest request) {
        OrderResponse response = orderService.createOrder(request);
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    @GetMapping("/{orderId}")
    public ResponseEntity<OrderResponse> getOrder(@PathVariable Long orderId, Authentication authentication) {
        // JWT Filter created the authentication using user.getEmail() as the principal
        // authentication.getName() returns the logged in user's email.
        String email = authentication.getName();

        OrderResponse response = orderService.getOrderByIdForUser(orderId, email);
        return ResponseEntity.status(HttpStatus.OK).body(response);
    }

    /*
     * @GetMapping
     * public ResponseEntity<List<OrderResponse>> getAllOrders() {
     * List<OrderResponse> response = orderService.getAllOrders();
     * return ResponseEntity.ok(response);
     * }
     */

    @GetMapping
    public ResponseEntity<OrderPageResponse> getAllOrders(
            @RequestParam(defaultValue = "0") @Min(value = 0, message = "Page number cannot be negative") int page,

            @RequestParam(defaultValue = "5") @Min(value = 1, message = "Page size must be at least 1") @Max(value = 100, message = "Page size cannot exceed 100") int size,

            @RequestParam(defaultValue = "id") String sortBy,

            @RequestParam(defaultValue = "asc") String direction) {
        OrderPageResponse response = orderService.getAllOrders(page, size, sortBy, direction);
        return ResponseEntity.ok(response);
    }

    @GetMapping("/customer/{customerId}")
    public ResponseEntity<List<OrderResponse>> getOrderByCustomerId(@PathVariable Long customerId) {
        return ResponseEntity.ok(orderService.getOrdersByCustomerId(customerId));
    }

    @GetMapping("/status/{status}")
    public ResponseEntity<List<OrderResponse>> getOrdersByStatus(@PathVariable String status) {
        return ResponseEntity.ok(orderService.getOrdersByStatus(status));
    }

    @PatchMapping("/{id}/status")
    // Update order status
    public ResponseEntity<OrderResponse> updateOrderStatus(
            @PathVariable Long id,
            @Valid @RequestBody UpdateOrderStatusRequest request) {
        OrderResponse response = orderService.updateOrderStatus(id, request);
        return ResponseEntity.ok(response);
    }

}
