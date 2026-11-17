package com.vengalarao.enterprise_order_platform.integration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

import javax.print.attribute.standard.Media;

import org.h2.command.ddl.CreateAggregate;
import org.hibernate.mapping.PrimaryKey;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.cglib.core.Local;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.vengalarao.enterprise_order_platform.dto.CreateOrderItemRequest;
import com.vengalarao.enterprise_order_platform.dto.CreateOrderRequest;
import com.vengalarao.enterprise_order_platform.dto.UpdateOrderStatusRequest;
import com.vengalarao.enterprise_order_platform.entity.Customer;
import com.vengalarao.enterprise_order_platform.entity.Order;
import com.vengalarao.enterprise_order_platform.entity.OrderItem;
import com.vengalarao.enterprise_order_platform.entity.OrderStatus;
import com.vengalarao.enterprise_order_platform.entity.Product;
import com.vengalarao.enterprise_order_platform.repository.CustomerRepository;
import com.vengalarao.enterprise_order_platform.repository.OrderItemRepository;
import com.vengalarao.enterprise_order_platform.repository.OrderRepository;
import com.vengalarao.enterprise_order_platform.repository.ProductRepository;

import tools.jackson.databind.ObjectMapper;

@SpringBootTest // Full spring context
@AutoConfigureMockMvc // Let's you hit real controller endpoints without starting a real server.
@ActiveProfiles("test") // Uses your H2 configuration real repositories are injected
public class OrderIntegrationTest {

        @Autowired
        private MockMvc mockMvc;

        @Autowired
        private ObjectMapper objectMapper;

        @Autowired
        private CustomerRepository customerRepository;

        @Autowired
        private ProductRepository productRepository;

        @Autowired
        private OrderRepository orderRepository;

        @Autowired
        private OrderItemRepository orderItemRepository;

        @BeforeEach
        // CLEAN UP: In order to avoid test data being used by two different tests i.e
        // one test
        // can leave rows behind that can affect another test.
        void setUp() {
                // Order of deletion matters because of foreign keys: order_items references
                // orders/products AND orders references customers. So, delete children first
                // that gives each test a clean database.
                orderItemRepository.deleteAll();
                orderRepository.deleteAll();
                productRepository.deleteAll();
                customerRepository.deleteAll();
        }

        @Test
        void createOrder_shouldPersistOrderAndReduceStock() throws Exception {
                // Arrange: Save real customer and product into H2
                Customer customer = new Customer();
                customer.setEmail("john@test.com");
                customer.setFirstName("John");
                customer.setLastName("Doe");
                customer.setActive(true);
                customer = customerRepository.save(customer);

                Product product = new Product();
                product.setActive(true);
                product.setName("Wireless Mouse");
                product.setDescription("Bluetooth mouse");
                product.setPrice(new BigDecimal("20.99"));
                product.setStockQuantity(10);
                product = productRepository.save(product);

                CreateOrderRequest request = new CreateOrderRequest(customer.getId(),
                                List.of(new CreateOrderItemRequest(product.getId(), 2)));

                // Act:/api/order through mockMvc
                mockMvc.perform(
                                post("/api/orders")
                                                .contentType(MediaType.APPLICATION_JSON)
                                                .content(objectMapper.writeValueAsString(request))

                )
                                // Assert HTTP: 201 +correct response fields
                                .andExpect(status().isCreated())
                                .andExpect(jsonPath("$.customerId").value(customer.getId()))
                                .andExpect(jsonPath("$.status").value("CREATED"))
                                .andExpect(jsonPath("$.totalAmount").value(41.98))
                                .andExpect(jsonPath("$.items.length()").value(1))
                                .andExpect(jsonPath("$.items[0].productId").value(product.getId()))
                                .andExpect(jsonPath("$.items[0].quantity").value(2))
                                .andExpect(jsonPath("$.items[0].unitPrice").value(20.99))
                                .andExpect(jsonPath("$.items[0].lineTotal").value(41.98));

                List<Order> orders = orderRepository.findAll();
                assertEquals(1, orders.size());

                // Assert DB:order exists, order_item exist and stock reduced.
                Order savedOrder = orders.get(0);
                assertEquals(customer.getId(), savedOrder.getCustomer().getId());
                assertEquals(OrderStatus.CREATED, savedOrder.getStatus());
                assertEquals(new BigDecimal("41.98"), savedOrder.getTotalAmount());

                List<OrderItem> orderItems = orderItemRepository.findAll();
                assertEquals(1, orderItems.size());
                OrderItem savedItem = orderItems.get(0);
                assertEquals(savedOrder.getId(), savedItem.getOrder().getId());
                assertEquals(product.getId(), savedItem.getProduct().getId());
                assertEquals(2, savedItem.getQuantity());
                assertEquals(new BigDecimal("20.99"), savedItem.getUnitPrice());

                Product updatedProduct = productRepository.findById(product.getId()).orElseThrow();
                assertEquals(8, updatedProduct.getStockQuantity());

        }

        @Test
        void createOrder_shouldReturnConflictWhenStockIsInsufficient() throws Exception {
                // If product stock that we have is 3 and request quantity is 5 then an
                // exception must be thrown.
                // This tests more than 409 CONFLICT, orders, order_items table should have 0
                // rows and product stock should remain unchanged i.e 3.

                Customer customer = new Customer();
                customer.setActive(true);
                customer.setFirstName("John");
                customer.setLastName("Doe");
                customer.setEmail("john@test.com");
                customer = customerRepository.save(customer); // save the returned entity back on customer

                Product product = new Product();
                product.setName("Wireless Mouse");
                product.setPrice(new BigDecimal("20.99"));
                product.setStockQuantity(3);
                product.setActive(true);
                product.setDescription("Bluetooth mouse");
                product = productRepository.save(product);

                CreateOrderRequest request = new CreateOrderRequest(
                                customer.getId(),
                                List.of(
                                                new CreateOrderItemRequest(
                                                                product.getId(),
                                                                5)));

                // API Assertion
                mockMvc.perform(
                                post("/api/orders")
                                                .contentType(MediaType.APPLICATION_JSON)
                                                .content(objectMapper.writeValueAsString(request)))
                                .andExpect(status().isConflict())
                                .andExpect(jsonPath("$.message")
                                                .value("Insufficient stock for product: Wireless Mouse"));

                assertEquals(0, orderRepository.count());
                assertEquals(0, orderItemRepository.count());

                // Check if product's stock in DB is unchanged
                Product updatedProduct = productRepository.findById(product.getId()).orElseThrow();
                assertEquals(3, updatedProduct.getStockQuantity());

        }

        @Test
        void createOrder_shouldMergeDuplicateProductsIntoSingleOrderItem() throws Exception {
                Customer customer = new Customer();
                customer.setActive(true);
                customer.setFirstName("John");
                customer.setLastName("Doe");
                customer.setEmail("john@test.com");
                customer = customerRepository.save(customer);

                Product product = new Product();
                product.setActive(true);
                product.setName("Wireless Mouse");
                product.setDescription("Bluetooth Mouse");
                product.setPrice(new BigDecimal("20.99"));
                product.setStockQuantity(10);
                product = productRepository.save(product);

                CreateOrderRequest request = new CreateOrderRequest(
                                customer.getId(),
                                List.of(
                                                new CreateOrderItemRequest(product.getId(), 2),
                                                new CreateOrderItemRequest(product.getId(), 3)));

                // API Call and Assertions
                mockMvc.perform(
                                post("/api/orders")
                                                .contentType(MediaType.APPLICATION_JSON)
                                                .content(objectMapper.writeValueAsString(request)))
                                .andExpect(status().isCreated())
                                .andExpect(jsonPath("$.customerId").value(customer.getId()))
                                .andExpect(jsonPath("$.status").value("CREATED"))
                                .andExpect(jsonPath("$.totalAmount").value(104.95))
                                .andExpect(jsonPath("$.items.length()").value(1))
                                .andExpect(jsonPath("$.items[0].quantity").value(5))
                                .andExpect(jsonPath("$.items[0].lineTotal").value(104.95));

                // DB Checks
                List<Order> orders = orderRepository.findAll();
                List<OrderItem> orderItems = orderItemRepository.findAll();
                assertEquals(1, orders.size());
                assertEquals(1, orderItems.size());
                // Check stock quantity in saved order item
                OrderItem savedOrderItem = orderItems.get(0);
                assertEquals(5, savedOrderItem.getQuantity());
                // Check product stock quantity from the DB
                Product updatedproduct = productRepository.findById(product.getId()).orElseThrow();
                assertEquals(5, updatedproduct.getStockQuantity());
        }

        @Test
        /*
         * Set only the fields required by the code path being tested.
         * Here, status and customer are needed because updateOrderStatus() and
         * mapToResponse() access them.
         *
         * orderItems is not set explicitly because the entity initializes it as an
         * empty list. For CREATED -> PROCESSING, no OrderItem/Product data is needed.
         *
         * JSON assertions use "PROCESSING" because enums are serialized as strings
         * in the HTTP response.
         */
        void updateOrderStatus_shouldPersistStatusChange() throws Exception {
                // Arrange: We need customer and order data in the DB.
                Customer customer = new Customer();
                customer.setActive(true);
                customer.setFirstName("John");
                customer.setLastName("Test");
                customer.setEmail("john@test.com");
                customer = customerRepository.save(customer);

                Order order = new Order();
                // Not setting the orderItems as it is not relevant here, we just need to verify
                // if update status works as expected and when a new order is created, we set
                // the orderItems point to empty ArrayList. So, it won't throw any
                // NullPointerException if not set explicitly with setters.
                order.setCustomer(customer);
                order.setOrderDate(LocalDateTime.now());
                order.setStatus(OrderStatus.CREATED);
                order.setTotalAmount(new BigDecimal("41.98"));
                order = orderRepository.save(order);

                UpdateOrderStatusRequest request = new UpdateOrderStatusRequest();
                request.setStatus(OrderStatus.PROCESSING);

                /*
                 * PATCH /api/orders/{id}/status
                 * → 200 OK
                 * → response status = PROCESSING
                 * → DB status = PROCESSING
                 */

                mockMvc.perform(
                                patch("/api/orders/{id}/status", order.getId())
                                                .contentType(MediaType.APPLICATION_JSON)
                                                .content(objectMapper.writeValueAsString(request)))
                                .andExpect(status().isOk())
                                .andExpect(jsonPath("$.id").value(order.getId()))
                                .andExpect(jsonPath("$.status").value(OrderStatus.PROCESSING.name()));

                // DB Status
                Order updatedOrder = orderRepository.findById(order.getId()).orElseThrow();
                assertEquals(OrderStatus.PROCESSING, updatedOrder.getStatus());

        }

        @Test
        // Strongerdirty-checking integration than previous one because here we modified
        // two separate entities.
        void updateOrderStatus_shouldRestoreStockWhenCancelled() throws Exception {
                // Here we also need OrderItem and Product since we are restoring the stock
                // quantity
                Customer customer = new Customer();
                customer.setActive(true);
                customer.setFirstName("John");
                customer.setLastName("Test");
                customer.setEmail("john@test.com");
                customer = customerRepository.save(customer);

                Product product = new Product();
                product.setActive(true);
                product.setStockQuantity(10);
                product.setPrice(new BigDecimal("20.99"));
                product.setName("Wireless Mouse");
                product = productRepository.save(product);

                Order order = new Order();
                order.setCustomer(customer);
                order.setOrderDate(LocalDateTime.now());
                order.setStatus(OrderStatus.PROCESSING); // PROCESSING TO CANCELLED
                order.setTotalAmount(new BigDecimal("104.95"));
                order = orderRepository.save(order);

                OrderItem orderItem = new OrderItem();
                orderItem.setOrder(order);
                orderItem.setProduct(product);
                orderItem.setQuantity(5);
                orderItem.setUnitPrice(new BigDecimal("20.99"));
                orderItem = orderItemRepository.save(orderItem);

                UpdateOrderStatusRequest request = new UpdateOrderStatusRequest();
                request.setStatus(OrderStatus.CANCELLED);

                /*
                 * PATCH /api/orders/{id}/status
                 * → 200 OK
                 * → response status = CANCELLED
                 * 
                 * DB:
                 * order.status = CANCELLED
                 * product.stockQuantity = 15
                 */
                mockMvc.perform(
                                patch("/api/orders/{id}/status", order.getId())
                                                .contentType(MediaType.APPLICATION_JSON)
                                                .content(objectMapper.writeValueAsString(request)))
                                .andExpect(status().isOk())
                                // to ensure that we are referencinghe right order.
                                .andExpect(jsonPath("$.id").value(order.getId()))
                                .andExpect(jsonPath("$.status").value(OrderStatus.CANCELLED.name()));

                // DB Checks
                Order updatedOrder = orderRepository.findById(order.getId()).orElseThrow();
                assertEquals(OrderStatus.CANCELLED, updatedOrder.getStatus());

                Product updatedProduct = productRepository.findById(product.getId()).orElseThrow();
                assertEquals(15, updatedProduct.getStockQuantity());

                // In order to ensure that we have not deleted the OrderItem from DB use below
                // assertion. Not mandatory.
                assertEquals(1, orderItemRepository.count());

        }

        @Test
        void updateOrderStatus_shouldReturnConflictWhenTransitionIsInvalid() throws Exception {
                // Curr status is PROCESSING, requested status is DELIVERED
                Customer customer = new Customer();
                customer.setActive(true);
                customer.setFirstName("John");
                customer.setLastName("Test");
                customer.setEmail("john@test.com");
                customer = customerRepository.save(customer);

                Order order = new Order();
                order.setOrderDate(LocalDateTime.now());
                order.setStatus(OrderStatus.PROCESSING);
                order.setCustomer(customer);
                order.setTotalAmount(new BigDecimal("104.95"));
                order = orderRepository.save(order);

                UpdateOrderStatusRequest request = new UpdateOrderStatusRequest();
                request.setStatus(OrderStatus.DELIVERED);

                /*
                 * PATCH /api/orders/{id}/status
                 * → 409 CONFLICT
                 * → order status in DB remains PROCESSING
                 */

                mockMvc.perform(
                                patch("/api/orders/{id}/status", order.getId())
                                                .contentType(MediaType.APPLICATION_JSON)
                                                .content(objectMapper.writeValueAsString(request)))
                                .andExpect(status().isConflict())
                                .andExpect(jsonPath("$.status").value(409))
                                .andExpect(jsonPath("$.message")
                                                .value("Order transition from PROCESSING to DELIVERED for order id "
                                                                + order.getId() + " is not allowed"));
                // DB Check.
                Order updatedOrder = orderRepository.findById(order.getId()).orElseThrow();
                assertEquals(OrderStatus.PROCESSING, updatedOrder.getStatus());
        }

        @Test
        void updateOrderStatus_shouldThrowWhenOrderIsNotFound() throws Exception {
                UpdateOrderStatusRequest request = new UpdateOrderStatusRequest();
                request.setStatus(OrderStatus.PROCESSING);

                // Order doesn't exist so need not create an order, we just need the orderId to
                // validate this scenario.
                mockMvc.perform(
                                patch("/api/orders/{id}/status", 99L)
                                                .contentType(MediaType.APPLICATION_JSON)
                                                .content(objectMapper.writeValueAsString(request)))
                                .andExpect(status().isNotFound())
                                .andExpect(jsonPath("$.message").value("Order with id 99 not found"))
                                .andExpect(jsonPath("$.status").value(404));

                // DB verification on orders to ensure no order is added.
                assertEquals(0, orderRepository.count());
        }

        @Test
        void getOrderById_shouldReturnOrderWithItems() throws Exception {
                Customer customer = new Customer();
                customer.setActive(true);
                customer.setFirstName("John");
                customer.setLastName("Test");
                customer.setEmail("john@test.com");
                customer = customerRepository.save(customer);

                Product product = new Product();
                product.setActive(true);
                product.setPrice(new BigDecimal("20.99"));
                product.setStockQuantity(20);
                product.setName("Wireless Mouse");
                product.setDescription("Bluetooth Mouse");
                product = productRepository.save(product);

                Order order = new Order();
                order.setOrderDate(LocalDateTime.now());
                order.setStatus(OrderStatus.CREATED);
                order.setTotalAmount(new BigDecimal("41.98"));
                order.setCustomer(customer);
                order = orderRepository.save(order);

                OrderItem orderItem = new OrderItem();
                orderItem.setProduct(product);
                orderItem.setOrder(order);
                orderItem.setQuantity(2);
                orderItem.setUnitPrice(new BigDecimal("20.99"));
                orderItem = orderItemRepository.save(orderItem);

                mockMvc.perform(
                                get("/api/orders/{id}", order.getId())
                                                .contentType(MediaType.APPLICATION_JSON))
                                .andExpect(status().isOk())
                                .andExpect(jsonPath("$.id").value(order.getId()))
                                .andExpect(jsonPath("$.customerId").value(customer.getId()))
                                .andExpect(jsonPath("$.status").value(OrderStatus.CREATED.name()))
                                .andExpect(jsonPath("$.totalAmount").value(41.98))
                                .andExpect(jsonPath("$.items.length()").value(1))
                                .andExpect(jsonPath("$.items[0].productId").value(product.getId()))
                                .andExpect(jsonPath("$.items[0].productName").value("Wireless Mouse"))
                                .andExpect(jsonPath("$.items[0].quantity").value(2))
                                .andExpect(jsonPath("$.items[0].unitPrice").value(20.99))
                                .andExpect(jsonPath("$.items[0].lineTotal").value(41.98));

                // no DB assertions are required as we are not mutating the state in any way.

        }

        @Test
        void getOrderById_shouldReturnNotFoundWhenOrderDoesNotExist() throws Exception {

                // No Order is inserted into H2, so id 99 should not exist.
                mockMvc.perform(
                                get("/api/orders/{id}", 99L)) // content or contentType is not required as we are
                                                              // sending any request body.
                                .andExpect(status().isNotFound())
                                .andExpect(jsonPath("$.message").value("Order with id 99 is not found"))
                                .andExpect(jsonPath("$.status").value(404));
        }

        @Test
        void getAllOrders_shouldReturnPaginatedOrders() throws Exception {
                Customer customer = new Customer();
                customer.setActive(true);
                customer.setFirstName("John");
                customer.setLastName("Test");
                customer.setEmail("john@test.com");
                customer = customerRepository.save(customer);

                Order order1 = new Order();
                order1.setCustomer(customer);
                order1.setOrderDate(LocalDateTime.now().minusDays(1));
                order1.setStatus(OrderStatus.CREATED);
                order1.setTotalAmount(new BigDecimal("20.99"));
                order1 = orderRepository.save(order1);

                Order order2 = new Order();
                order2.setCustomer(customer);
                order2.setOrderDate(LocalDateTime.now());
                order2.setStatus(OrderStatus.PROCESSING);
                order2.setTotalAmount(new BigDecimal("41.98"));
                order2 = orderRepository.save(order2);

                mockMvc.perform(
                                get("/api/orders")
                                                .param("page", "0")
                                                .param("size", "1")
                                                .param("sortBy", "id")
                                                .param("direction", "asc"))
                                // 200 OK
                                // content.length = 1
                                // pageNumber = 0
                                // pageSize = 1
                                // totalElements = 2
                                // totalPages = 2
                                // first = true
                                // last = false
                                // Since we sort the result by id ASC, the first returned order should order 1.
                                .andExpect(status().isOk())
                                .andExpect(jsonPath("$.content.length()").value(1))
                                .andExpect(jsonPath("$.content[0].id").value(order1.getId()))
                                .andExpect(jsonPath("$.content[0].status").value(OrderStatus.CREATED.name()))
                                .andExpect(jsonPath("$.content[0].totalAmount").value(20.99))
                                .andExpect(jsonPath("$.pageNumber").value(0))
                                .andExpect(jsonPath("$.pageSize").value(1))
                                .andExpect(jsonPath("$.totalElements").value(2))
                                .andExpect(jsonPath("$.totalPages").value(2))
                                .andExpect(jsonPath("$.first").value(true))
                                .andExpect(jsonPath("$.last").value(false));

        }

        @Test
        void getAllOrders_shouldReturnSecondPage() throws Exception {
                Customer customer = new Customer();
                customer.setActive(true);
                customer.setFirstName("John");
                customer.setLastName("Test");
                customer.setEmail("john@test.com");
                customer = customerRepository.save(customer);

                Order order1 = new Order();
                order1.setCustomer(customer);
                order1.setOrderDate(LocalDateTime.now().minusDays(1));
                order1.setStatus(OrderStatus.CREATED);
                order1.setTotalAmount(new BigDecimal("20.99"));
                order1 = orderRepository.save(order1);

                Order order2 = new Order();
                order2.setCustomer(customer);
                order2.setOrderDate(LocalDateTime.now());
                order2.setStatus(OrderStatus.PROCESSING);
                order2.setTotalAmount(new BigDecimal("41.98"));
                order2 = orderRepository.save(order2);

                mockMvc.perform(
                                get("/api/orders")
                                                .param("page", "1")
                                                .param("size", "1")
                                                .param("sortBy", "id")
                                                .param("direction", "asc"))
                                .andExpect(status().isOk())
                                .andExpect(jsonPath("$.content.length()").value(1))
                                .andExpect(jsonPath("$.content[0].id").value(order2.getId()))
                                .andExpect(jsonPath("$.content[0].status").value(OrderStatus.PROCESSING.name()))
                                .andExpect(jsonPath("$.content[0].totalAmount").value(41.98))
                                .andExpect(jsonPath("$.pageNumber").value(1))
                                .andExpect(jsonPath("$.pageSize").value(1))
                                .andExpect(jsonPath("$.totalElements").value(2))
                                .andExpect(jsonPath("$.totalPages").value(2))
                                .andExpect(jsonPath("$.first").value(false))
                                .andExpect(jsonPath("$.last").value(true));

        }

        @Test
        void getAllOrders_shouldReturnBadRequestWhenPageIsNegative() throws Exception {
                mockMvc.perform(
                                get("/api/orders")
                                                .param("page", "-1")
                                                .param("size", "10")
                                                .param("sortBy", "id")
                                                .param("direction", "asc"))
                                .andExpect(status().isBadRequest())
                                .andExpect(jsonPath("$.message").value("Page number cannot be negative"));
        }

        @Test
        void getAllOrders_shouldReturnBadRequestWhenSizeIsZero() throws Exception {
                mockMvc.perform(
                                get("/api/orders")
                                                .param("page", "1")
                                                .param("size", "0")
                                                .param("sortBy", "id")
                                                .param("direction", "asc"))
                                .andExpect(status().isBadRequest())
                                .andExpect(jsonPath("$.message").value("Page size must be at least 1"));
        }

        @Test
        void getAllOrders_shouldReturnBadRequestWhenSizeExceedsMaximum() throws Exception {
                mockMvc.perform(
                                get("/api/orders")
                                                .param("page", "1")
                                                .param("size", "101")
                                                .param("sortBy", "id")
                                                .param("direction", "asc"))
                                .andExpect(status().isBadRequest())
                                .andExpect(jsonPath("$.message").value("Page size cannot exceed 100"));
        }

        // sortBy and direction validations for Fetching Paginated Orders is imposed at
        // service level.
        @Test
        void getAllOrders_shouldReturnBadRequestWhenInvalidSortByAttributeIsPassed() throws Exception {
                mockMvc.perform(
                                get("/api/orders")
                                                .param("page", "0")
                                                .param("size", "1")
                                                .param("sortBy", "randomField")
                                                .param("direction", "asc"))
                                .andExpect(status().isBadRequest())
                                .andExpect(jsonPath("$.message").value("Invalid sort field: randomField"));
        }

        @Test
        void getAllOrders_shouldReturnBadRequestWhenInvalidDirectionAttributeIsPassed() throws Exception {
                mockMvc.perform(
                                get("/api/orders")
                                                .param("page", "0")
                                                .param("size", "1")
                                                .param("sortBy", "id")
                                                .param("direction", "sideways"))
                                .andExpect(status().isBadRequest())
                                .andExpect(jsonPath("$.message")
                                                .value("Sort direction must be either 'asc' or 'desc'"));
        }

        @Test
        // Since we already test the entire mapping of order, customer, orderItem and
        // product in
        // getOrderById_shouldReturnOrderWithItems() there is no need for that in below
        // test.
        void getOrdersByCustomer_shouldReturnOnlyOrdersForThatCustomer() throws Exception {
                /*
                 * RULE:
                 * Directly accessed relation
                 * → must exist in test data
                 * 
                 * Relation accessed only while iterating a collection
                 * → not needed if that collection is empty
                 */

                // existing customer with orders
                // → 200 OK
                // → only that customer's orders are returned
                Customer customer = new Customer();
                customer.setActive(true);
                customer.setFirstName("John");
                customer.setLastName("Test");
                customer.setEmail("john@test.com");
                customer = customerRepository.save(customer);

                Customer otherCustomer = new Customer();
                otherCustomer.setActive(true);
                otherCustomer.setFirstName("Michael");
                otherCustomer.setLastName("Test");
                otherCustomer.setEmail("michael@dundermifflin.com");
                otherCustomer = customerRepository.save(otherCustomer);

                // Map orders to these customers
                Order order1 = new Order();
                order1.setCustomer(customer);
                order1.setOrderDate(LocalDateTime.now());
                order1.setStatus(OrderStatus.CREATED);
                order1.setTotalAmount(new BigDecimal("20.99"));
                order1 = orderRepository.save(order1);

                Order order2 = new Order();
                order2.setCustomer(customer);
                order2.setOrderDate(LocalDateTime.now());
                order2.setStatus(OrderStatus.PROCESSING);
                order2.setTotalAmount(new BigDecimal("41.98"));
                order2 = orderRepository.save(order2);

                Order otherCustomerOrder = new Order();
                otherCustomerOrder.setCustomer(otherCustomer);
                otherCustomerOrder.setOrderDate(LocalDateTime.now());
                otherCustomerOrder.setStatus(OrderStatus.CREATED);
                otherCustomerOrder.setTotalAmount(new BigDecimal("15.99"));
                otherCustomerOrder = orderRepository.save(otherCustomerOrder);

                // THe test runs fine without us creating Product, OrderItem because the
                // orderItem is initialized to empty array list and we are accessing product
                // details for each orderItem inside the mapToResponse() since the list empty we
                // are never going inside the loop and accessing product details.
                // This is NOT the case for customer since we are accessing the customer.getId()
                // outside loop without customer initialized the flow will throw
                // NullPointerException
                mockMvc.perform(
                                get("/api/orders/customer/{customerId}", customer.getId()))
                                .andExpect(status().isOk())
                                .andExpect(jsonPath("$.length()").value(2))
                                .andExpect(jsonPath("$[0].customerId").value(customer.getId()))
                                .andExpect(jsonPath("$[1].customerId").value(customer.getId()));

        }

        @Test
        void getOrdersByCustomer_shouldReturnEmptyListWhenCustomerHasNoOrders() throws Exception {
                Customer customer = new Customer();
                customer.setActive(true);
                customer.setFirstName("John");
                customer.setLastName("Test");
                customer.setEmail("john@test.com");
                customer = customerRepository.save(customer);

                // No Order setup is needed because this scenario verifies an existing customer
                // with no orders returns 200 OK and an empty list.
                mockMvc.perform(
                                get("/api/orders/customer/{customerId}", customer.getId()))
                                .andExpect(status().isOk())
                                .andExpect(jsonPath("$.length()").value(0));

        }

        @Test
        void getOrdersByCustomer_shouldReturnNotFoundWhenCustomerDoesNotExist() throws Exception {
                mockMvc.perform(
                                get("/api/orders/customer/{customerId}", 99L))
                                .andExpect(status().isNotFound())
                                .andExpect(jsonPath("$.message").value("Customer with id 99 not found"));
        }

        @Test
        void getOrdersByStatus_shouldReturnOnlyOrdersWithRequestedStatus() throws Exception {
                // Customer has three orders: 2 with CREATED and 1 with PROCESSING status.
                // Similar to customer-filter test,we don not require orderItem or product
                // information here because testing by status, and empty orderItems in allowed.
                Customer customer = new Customer();
                customer.setActive(true);
                customer.setFirstName("John");
                customer.setLastName("Test");
                customer.setEmail("john@test.com");
                customer = customerRepository.save(customer);

                // Map orders with customers.
                Order order1 = new Order();
                order1.setCustomer(customer);
                order1.setStatus(OrderStatus.CREATED);
                order1.setOrderDate(LocalDateTime.now());
                order1.setTotalAmount(new BigDecimal("12.99"));
                order1 = orderRepository.save(order1);

                Order order2 = new Order();
                order2.setCustomer(customer);
                order2.setStatus(OrderStatus.CREATED);
                order2.setOrderDate(LocalDateTime.now());
                order2.setTotalAmount(new BigDecimal("22.99"));
                order2 = orderRepository.save(order2);

                Order order3 = new Order();
                order3.setCustomer(customer);
                order3.setStatus(OrderStatus.PROCESSING);
                order3.setOrderDate(LocalDateTime.now());
                order3.setTotalAmount(new BigDecimal("33.99"));
                order3 = orderRepository.save(order3);

                mockMvc.perform(
                                get("/api/orders/status/{status}", OrderStatus.CREATED.name()))
                                .andExpect(status().isOk())
                                .andExpect(jsonPath("$.length()").value(2))
                                .andExpect(jsonPath("$[0].status").value(OrderStatus.CREATED.name()))
                                .andExpect(jsonPath("$[1].status").value(OrderStatus.CREATED.name()));
        }

        @Test
        void getOrdersByStatus_shouldReturnEmptyListWhenNoOrdersMatch() throws Exception {
                Customer customer = new Customer();
                customer.setActive(true);
                customer.setFirstName("John");
                customer.setLastName("Test");
                customer.setEmail("john@test.com");
                customer = customerRepository.save(customer);

                Order order = new Order();
                order.setCustomer(customer);
                order.setStatus(OrderStatus.CREATED);
                order.setOrderDate(LocalDateTime.now());
                order.setTotalAmount(new BigDecimal("12.99"));
                orderRepository.save(order);

                // No CANCELLED orders exist, so the endpoint should return 200 OK
                // with an empty list.
                mockMvc.perform(
                                get("/api/orders/status/{status}", OrderStatus.CANCELLED.name()))
                                .andExpect(status().isOk())
                                .andExpect(jsonPath("$.length()").value(0));
        }

        @Test
        void getOrdersByStatus_shouldReturnBadRequestWhenStatusIsInvalid() throws Exception {
                mockMvc.perform(
                                get("/api/orders/status/{status}", "GENERATED"))
                                .andExpect(status().isBadRequest())
                                .andExpect(jsonPath("$.message").value("Invalid order status: GENERATED"))
                                .andExpect(jsonPath("$.status").value(400));
        }

}