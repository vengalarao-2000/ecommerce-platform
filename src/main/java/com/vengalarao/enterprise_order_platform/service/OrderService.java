package com.vengalarao.enterprise_order_platform.service;

import java.math.BigDecimal;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;

import com.vengalarao.enterprise_order_platform.dto.CreateOrderItemRequest;
import com.vengalarao.enterprise_order_platform.dto.CreateOrderRequest;
import com.vengalarao.enterprise_order_platform.dto.OrderItemResponse;
import com.vengalarao.enterprise_order_platform.dto.OrderPageResponse;
import com.vengalarao.enterprise_order_platform.dto.OrderResponse;
import com.vengalarao.enterprise_order_platform.dto.UpdateOrderStatusRequest;
import com.vengalarao.enterprise_order_platform.entity.Customer;
import com.vengalarao.enterprise_order_platform.entity.Order;
import com.vengalarao.enterprise_order_platform.entity.OrderItem;
import com.vengalarao.enterprise_order_platform.entity.OrderStatus;
import com.vengalarao.enterprise_order_platform.entity.Product;
import com.vengalarao.enterprise_order_platform.entity.User;
import com.vengalarao.enterprise_order_platform.entity.UserRole;
import com.vengalarao.enterprise_order_platform.exception.CustomerInactiveException;
import com.vengalarao.enterprise_order_platform.exception.CustomerNotFoundException;
import com.vengalarao.enterprise_order_platform.exception.InsufficientStockException;
import com.vengalarao.enterprise_order_platform.exception.OrderNotFoundException;
import com.vengalarao.enterprise_order_platform.exception.OrderStatusTransitionNotAllowedException;
import com.vengalarao.enterprise_order_platform.exception.ProductInactiveException;
import com.vengalarao.enterprise_order_platform.exception.ProductNotFoundException;
import com.vengalarao.enterprise_order_platform.repository.CustomerRepository;
import com.vengalarao.enterprise_order_platform.repository.OrderItemRepository;
import com.vengalarao.enterprise_order_platform.repository.OrderRepository;
import com.vengalarao.enterprise_order_platform.repository.ProductRepository;
import com.vengalarao.enterprise_order_platform.repository.UserRepository;

import org.springframework.transaction.annotation.Transactional;

@Service
public class OrderService {

    private final OrderRepository orderRepository;
    private final OrderItemRepository orderItemRepository;
    private final CustomerRepository customerRepository;
    private final ProductRepository productRepository;
    private final UserRepository userRepository;

    public OrderService(
            OrderRepository orderRepository,
            OrderItemRepository orderItemRepository,
            CustomerRepository customerRepository,
            ProductRepository productRepository,
            UserRepository userRepository) {
        this.orderRepository = orderRepository;
        this.orderItemRepository = orderItemRepository;
        this.customerRepository = customerRepository;
        this.productRepository = productRepository;
        this.userRepository = userRepository;
    }

    @Transactional
    public OrderResponse createOrder(CreateOrderRequest request) {
        // 1. Check for existing customer with request id passed.
        Customer customer = customerRepository.findById(request.getCustomerId())
                .orElseThrow(
                        () -> new CustomerNotFoundException("Customer not found with id: " + request.getCustomerId()));

        // 2. Check if customer is active or not
        // Since active is of type Boolean there might be chances of this field being
        // null to avoid NullPointerException it is safe to use the below instead of
        // !customer.getActive()
        if (!Boolean.TRUE.equals(customer.getActive())) {
            // Later on will create a custom exception like CustomerInactiveException and
            // return 409 CONFLICT as customer exists but their current state does not allow
            // the requested operation.
            throw new CustomerInactiveException("Customer with id '" + customer.getId() + "' is inactive.");
        }

        Map<Long, Integer> quantitiesByProductId = new HashMap<>();
        // Group by productId, sum quantity. {productId: 5, quantity: 3}, {product: 5,
        // quantity: 2} will merge as one {productId: 5, quantity: 5}
        for (CreateOrderItemRequest itemRequest : request.getItems()) {
            quantitiesByProductId.merge(itemRequest.getProductId(), itemRequest.getQuantity(), Integer::sum);
        }

        List<OrderItem> orderItems = new ArrayList<>();
        BigDecimal totalAmount = BigDecimal.ZERO;

        // 3. Loop thru quantitiesByProductId and check if product exists, if active of
        // product is false, if stock quanity request is <= avbl stock quantity.
        for (Map.Entry<Long, Integer> entry : quantitiesByProductId.entrySet()) {
            Long productId = entry.getKey();
            Integer quantity = entry.getValue();

            // Check if product id exist
            Product product = productRepository.findById(productId)
                    .orElseThrow(() -> new ProductNotFoundException("Product with id " + productId + " doesn't exist"));
            // check if product is active
            if (!Boolean.TRUE.equals(product.getActive())) {
                // False and null triggers this block
                // IllegalStateException as we have data in DB but not in a valid state
                throw new ProductInactiveException("Product with id " + product.getId() + " is inactive");
            }

            // check if avbl stock quanity > requested quantity
            if (quantity > product.getStockQuantity()) {
                throw new InsufficientStockException("Insufficient stock for product: " + product.getName());
            }

            // Once all validations pass, create the OrderItem
            OrderItem orderItem = new OrderItem();
            orderItem.setProduct(product);
            orderItem.setQuantity(quantity);
            orderItem.setUnitPrice(product.getPrice());

            // Calculate line total
            BigDecimal lineTotal = product.getPrice().multiply(BigDecimal.valueOf(quantity));

            totalAmount = totalAmount.add(lineTotal);
            orderItems.add(orderItem);

        }

        // Iterate over OrderItems and update the product stock. Doing this outside as
        // if the request has 2 products and 1st product passed stock validation and for
        // the second one if validation fails we would have mutated the stock quantity
        // for product 1 already if product is updated inside the loop. Although
        // @Transactional rolls back the changes it is a good practice to update stock
        // quantity once all products validation is done.
        for (OrderItem orderItem : orderItems) {
            Product product = orderItem.getProduct();
            // As Product entities are loaded inside the transaction, hibernate tracks them.
            // Their new stock qunatities can be written during flush/commit through dirty
            // checking.
            product.setStockQuantity(product.getStockQuantity() - orderItem.getQuantity());
        }

        // Create the Order entity
        Order order = new Order();
        order.setCustomer(customer);
        order.setOrderDate(LocalDateTime.now());
        order.setTotalAmount(totalAmount);
        order.setStatus(OrderStatus.CREATED);
        // save the order first, this will generate order_id, since order_items.order_id
        // is NOT NULL we need order_id before saving order item and set it.
        Order savedOrder = orderRepository.save(order);

        // Connect each OrderItem back to its Order.
        // This step is mandatory as OrderItem is the owning side of the relationship
        for (OrderItem orderItem : orderItems) {
            orderItem.setOrder(savedOrder);
        }

        // save all OrderItems
        List<OrderItem> savedOrderItems = orderItemRepository.saveAll(orderItems);

        // Now that we have savedOrder and savedOrderItems, next we need to convert
        // these objects into OrderResponse.

        return mapToResponse(savedOrder, savedOrderItems);

    }

    @Transactional(readOnly = true)
    public OrderResponse getOrderByIdForUser(Long id, String email) {
        User user = userRepository.findByEmailIgnoreCase(email)
                .orElseThrow(() -> new RuntimeException("User not found"));

        Order order = orderRepository.findByIdWithDetails(id)
                .orElseThrow(() -> new OrderNotFoundException("Order with id " + id + " is not found"));

        // Admin can access any order
        if (user.getRole() == UserRole.ADMIN) {
            return mapToResponse(order, order.getOrderItems());
        }

        Customer customer = customerRepository.findByUserEmailIgnoreCase(email)
                .orElseThrow(() -> new RuntimeException("Customer profile not found"));

        // Customer can access only orders belonging to their own customer profile.
        if (!order.getCustomer().getId().equals(customer.getId())) {
            throw new AccessDeniedException(
                    "You are not allowed to access this order");
        }
        return mapToResponse(order, order.getOrderItems());
    }

    /*
     * @Transactional(readOnly = true)
     * public List<OrderResponse> getAllOrders() {
     * List<Order> orders = orderRepository.findAllWithDetails();
     * //Map each Order into OrderResponse before returning.
     * return orders.stream()
     * .map(order -> mapToResponse(order, order.getOrderItems()))
     * .toList();
     * }
     */

    @Transactional(readOnly = true)
    public OrderPageResponse getAllOrders(
            int page,
            int size,
            String sortBy,
            String direction) {
        if (!direction.equalsIgnoreCase("desc") && !direction.equalsIgnoreCase("asc")) {
            // direction is other than asc or desc
            throw new IllegalArgumentException("Sort direction must be either 'asc' or 'desc'");
        }

        Sort.Direction sortDirection = direction.equalsIgnoreCase("desc")
                ? Sort.Direction.DESC
                : Sort.Direction.ASC;

        List<String> allowedSortBy = List.of("id", "orderDate", "totalAmount", "status");
        if (!allowedSortBy.contains(sortBy)) {
            throw new IllegalArgumentException("Invalid sort field: " + sortBy);
        }

        // start by defining sortDirection and Pageable.
        Pageable pageable = PageRequest.of(page, size, Sort.by(sortDirection, sortBy));

        // 1. Fetch Paginated order IDs.
        // 2. As pagiation is being we need to get the total count, so count(*) will
        // also be executed to find this.
        Page<Long> orderIdPage = orderRepository.findOrderIds(pageable);

        // Extract Order Ids from oorderIdPage using the getContent()
        List<Long> orderIds = orderIdPage.getContent();

        // handle empty page case before calling the IN (:ids) query
        if (orderIds.isEmpty()) {
            return new OrderPageResponse(
                    List.of(),
                    orderIdPage.getNumber(),
                    orderIdPage.getSize(),
                    orderIdPage.getTotalElements(),
                    orderIdPage.getTotalPages(),
                    orderIdPage.isFirst(),
                    orderIdPage.isLast());
        }

        // 3.Fetch the full details of those Ids
        List<Order> detailedOrders = orderRepository.findAllWithDetailsByIds(orderIds);
        // To preserve the order of orderIds we'll use a Map
        Map<Long, Order> ordersById = detailedOrders.stream()
                .collect(Collectors.toMap(Order::getId, order -> order));
        // Rebuild the ordered list using original IDs.
        List<OrderResponse> responses = orderIds.stream()
                .map(ordersById::get) // gets the associated orders with orderId.
                .map(order -> mapToResponse(order, order.getOrderItems()))
                .toList();
        return new OrderPageResponse(
                responses,
                orderIdPage.getNumber(),
                orderIdPage.getSize(),
                orderIdPage.getTotalElements(),
                orderIdPage.getTotalPages(),
                orderIdPage.isFirst(),
                orderIdPage.isLast());

        /*
         * Flow::
         * Query 1
         * Page<Order>
         * ↓
         * IDs in correct requested order
         * [8, 5, 2]
         * 
         * Query 2
         * Fetch complete object graph (Join Query in Repo JPQL)
         * possibly [2, 8, 5]
         * 
         * Java reordering (Using Map)
         * ↓
         * [8, 5, 2]
         * 
         * Map to OrderResponse
         */

    }

    @Transactional(readOnly = true)
    public List<OrderResponse> getOrdersByCustomerId(Long customerId) {
        // Throw an exception when specified customer doesn't exist
        customerRepository.findById(customerId)
                .orElseThrow(() -> new CustomerNotFoundException("Customer with id " + customerId + " not found"));

        // Fetch the orders associated with this customer, if DB returns no orders then
        // return an empty list telling that this customer has no orders placed.
        List<Order> orders = orderRepository.findByCustomerIdWithDetails(customerId);

        return orders.stream()
                .map(order -> mapToResponse(order, order.getOrderItems()))
                .toList();

    }

    @Transactional(readOnly = true)
    public List<OrderResponse> getOrdersByStatus(String status) {
        OrderStatus orderStatus;
        // Convert string to enum i.e OrderStatus
        try {
            // During convertion if some other value is passed as a string to this method
            // then IllegalArgumentException is thrown. Hence in such case catch block throw
            // the exception and our GlobalExceptionHandler executes respective method from
            // there.
            orderStatus = OrderStatus.valueOf(status.toUpperCase());
        } catch (IllegalArgumentException exception) {
            throw new IllegalArgumentException("Invalid order status: " + status);
        }

        List<Order> orders = orderRepository.findByStatusWithDetails(orderStatus);
        return orders.stream()
                .map(order -> mapToResponse(order, order.getOrderItems()))
                .toList();
    }

    @Transactional
    /*
     * Does include the following operations:
     * valid transition -> 200 OK
     * invalid transition -> 409 CONFLICT
     * missing order -> 404 NOT FOUND
     * invalid enum/request body -> 400 BAD REQUEST
     */
    public OrderResponse updateOrderStatus(Long orderId, UpdateOrderStatusRequest request) {
        // 1. Find the orderId, return 404 if not found
        Order order = orderRepository.findById(orderId)
                .orElseThrow(() -> new OrderNotFoundException("Order with id " + orderId + " not found"));

        OrderStatus current = order.getStatus();
        OrderStatus nextStatus = request.getStatus();

        // 2. Check if valid transition from curr to nextStatus
        // Update the order status and save the entity (as we have @Transactional
        // hibernate automatically detects the changes to the entity and commits then
        // accordingly, no need to explicitly save) and returned mapped response
        if (!isValidTransition(current, nextStatus)) {
            throw new OrderStatusTransitionNotAllowedException(
                    "Order transition from " + current
                            + " to " + nextStatus
                            + " for order id " + orderId
                            + " is not allowed");
        }

        // Since cancellation is allowed from CREATED or PROCESSING, we restore the
        // inventory stock in such case.
        if (OrderStatus.CANCELLED == nextStatus) {
            // restore stock for every item in this order.
            for (OrderItem orderItem : order.getOrderItems()) {
                Product product = orderItem.getProduct();
                // current stock + orderItem quntity
                product.setStockQuantity(product.getStockQuantity() + orderItem.getQuantity());
            }
        }

        order.setStatus(nextStatus);
        return mapToResponse(order, order.getOrderItems());
    }

    private OrderResponse mapToResponse(Order savedOrder, List<OrderItem> savedOrderItems) {
        List<OrderItemResponse> itemResponses = savedOrderItems
                .stream()
                .map(orderItem -> {
                    BigDecimal lineTotal = orderItem.getUnitPrice()
                            .multiply(BigDecimal.valueOf(orderItem.getQuantity()));
                    return new OrderItemResponse(
                            orderItem.getId(),
                            orderItem.getProduct().getId(),
                            orderItem.getProduct().getName(),
                            orderItem.getQuantity(),
                            orderItem.getUnitPrice(),
                            lineTotal);
                }).toList();

        return new OrderResponse(
                savedOrder.getId(),
                savedOrder.getCustomer().getId(),
                savedOrder.getOrderDate(),
                savedOrder.getTotalAmount(),
                savedOrder.getStatus(),
                itemResponses);
    }

    private boolean isValidTransition(OrderStatus current, OrderStatus next) {
        // From Java 14+, switch directly evaluates to a boolean value
        // This is a switch expression not a statement hence we are using semicolon at
        // the end.
        return switch (current) {
            case CREATED -> next == OrderStatus.PROCESSING || next == OrderStatus.CANCELLED;
            case PROCESSING -> next == OrderStatus.SHIPPED || next == OrderStatus.CANCELLED;
            case SHIPPED -> next == OrderStatus.DELIVERED;
            case DELIVERED, CANCELLED -> false;
        };
    }

}
