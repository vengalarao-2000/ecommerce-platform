package com.vengalarao.enterprise_order_platform.service;

import java.lang.foreign.Linker.Option;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.*;

import com.vengalarao.enterprise_order_platform.dto.CreateOrderItemRequest;
import com.vengalarao.enterprise_order_platform.dto.CreateOrderRequest;
import com.vengalarao.enterprise_order_platform.dto.OrderResponse;
import com.vengalarao.enterprise_order_platform.dto.UpdateOrderStatusRequest;
import com.vengalarao.enterprise_order_platform.entity.Customer;
import com.vengalarao.enterprise_order_platform.entity.Product;
import com.vengalarao.enterprise_order_platform.exception.CustomerInactiveException;
import com.vengalarao.enterprise_order_platform.exception.CustomerNotFoundException;
import com.vengalarao.enterprise_order_platform.exception.InsufficientStockException;
import com.vengalarao.enterprise_order_platform.exception.OrderNotFoundException;
import com.vengalarao.enterprise_order_platform.exception.OrderStatusTransitionNotAllowedException;
import com.vengalarao.enterprise_order_platform.exception.ProductInactiveException;
import com.vengalarao.enterprise_order_platform.exception.ProductNotFoundException;
import com.vengalarao.enterprise_order_platform.entity.Order;
import com.vengalarao.enterprise_order_platform.entity.OrderItem;
import com.vengalarao.enterprise_order_platform.entity.OrderStatus;
import com.vengalarao.enterprise_order_platform.repository.CustomerRepository;
import com.vengalarao.enterprise_order_platform.repository.OrderItemRepository;
import com.vengalarao.enterprise_order_platform.repository.OrderRepository;
import com.vengalarao.enterprise_order_platform.repository.ProductRepository;

@ExtendWith(MockitoExtension.class)
public class OrderServiceTest {
        @Mock
        private OrderRepository orderRepository;

        @Mock
        private OrderItemRepository orderItemRepository;

        @Mock
        private ProductRepository productRepository;

        @Mock // Ones annotated with Mocks are fake dependencies.
        private CustomerRepository customerRepository;

        @InjectMocks // This creates real OrderService and injects those mocks here
        private OrderService orderService;

        @Test
        void createOrder_shouldCreateOrderSuccessfully() {
                /*
                 * Arrange
                 * → prepare customer
                 * → prepare product
                 * → prepare request
                 * → tell mocks what to return
                 * 
                 * Act
                 * → call orderService.createOrder(request)
                 * 
                 * Assert
                 * → verify response
                 * → verify stock changed
                 * → verify repositories were called correctly
                 */
                // Arrange
                Customer customer = new Customer();
                customer.setId(1L);
                customer.setActive(true);

                Product product = new Product();
                product.setActive(true);
                product.setId(2L);
                product.setName("wireless keyboard");
                product.setPrice(new BigDecimal("20.99"));
                product.setStockQuantity(5);

                CreateOrderItemRequest itemRequest = new CreateOrderItemRequest(2L, 2);
                CreateOrderRequest orderRequest = new CreateOrderRequest(1L, List.of(itemRequest));

                // this means when orderService asks for customer with id 1, pretend the
                // repository found it
                when(customerRepository.findById(1L)).thenReturn(Optional.of(customer));
                when(productRepository.findById(2L)).thenReturn(Optional.of(product));
                // As orderRepository is mocked,there is no DB to generate the orderId. We need
                // to simulate that with below code
                when(orderRepository.save(any(Order.class)))
                                .thenAnswer(invocation -> {
                                        Order order = invocation.getArgument(0);
                                        order.setId(100L);
                                        return order;
                                });

                when(orderItemRepository.saveAll(anyList()))
                                .thenAnswer(
                                                invocation -> {
                                                        List<OrderItem> items = invocation.getArgument(0);
                                                        items.get(0).setId(1L);
                                                        return items;
                                                });

                // Act
                OrderResponse response = orderService.createOrder(orderRequest);

                // Assert
                assertEquals(100L, response.getId());
                assertEquals(1L, response.getCustomerId());
                assertEquals(OrderStatus.CREATED, response.getStatus());
                assertEquals(new BigDecimal("41.98"), response.getTotalAmount());
                assertEquals(1, response.getItems().size());
                // check stock quantity after placing the order
                assertEquals(3, product.getStockQuantity());
                assertEquals(2L, response.getItems().get(0).getProductId());
                assertEquals("wireless keyboard",
                                response.getItems().get(0).getProductName());
                assertEquals(2,
                                response.getItems().get(0).getQuantity());
                assertEquals(new BigDecimal("20.99"),
                                response.getItems().get(0).getUnitPrice());
                assertEquals(new BigDecimal("41.98"),
                                response.getItems().get(0).getLineTotal());

                // repository interactions
                verify(orderRepository, times(1)).save(any(Order.class));
                verify(orderItemRepository, times(1)).saveAll(anyList());
                verify(customerRepository, times(1))
                                .findById(1L);
                verify(productRepository, times(1))
                                .findById(2L);
        }

        @Test
        void createOrder_shouldThrowWhenCustomerNotFound() {
                // Arrange
                CreateOrderItemRequest itemRequest = new CreateOrderItemRequest(2L, 2);
                CreateOrderRequest orderRequest = new CreateOrderRequest(99L, List.of(itemRequest));
                // customer doesn't exist
                when(customerRepository.findById(99L)).thenReturn(Optional.empty());

                // Act + Assert
                CustomerNotFoundException exception = assertThrows(CustomerNotFoundException.class,
                                () -> orderService.createOrder(orderRequest));
                assertEquals("Customer not found with id: 99", exception.getMessage());

                // Once exception is thrown there should be no more DB calls that updates
                // stock,order, orderItem
                verify(customerRepository, times(1)).findById(99L);
                verify(productRepository, never()).findById(anyLong());
                verify(orderRepository, never()).save(any(Order.class));
                verify(orderItemRepository, never()).saveAll(anyList());
        }

        @Test
        void createOrder_shouldThrowWhenCustomerIsInactive() {
                // Arrange
                CreateOrderItemRequest itemRequest = new CreateOrderItemRequest(2L, 2);
                CreateOrderRequest orderRequest = new CreateOrderRequest(1L, List.of(itemRequest));
                Customer customer = new Customer();
                // As we only need id and active will set those fields for customer
                customer.setId(1L);
                customer.setActive(false);

                // When asked for a customer return customer
                when(customerRepository.findById(1L)).thenReturn(Optional.of(customer));

                // Act + Assert
                CustomerInactiveException exception = assertThrows(CustomerInactiveException.class,
                                () -> orderService.createOrder(orderRequest));
                assertEquals("Customer with id '1' is inactive.", exception.getMessage());
                // check DB calls
                verify(customerRepository, times(1)).findById(1L);
                verify(productRepository, never()).findById(anyLong());
                verify(orderRepository, never()).save(any(Order.class));
                verify(orderItemRepository, never()).saveAll(anyList());
        }

        @Test
        void createOrder_shouldThrowWhenProductNotFound() {
                // Arrange
                Customer customer = new Customer();
                customer.setId(1L);
                customer.setActive(true);

                CreateOrderItemRequest itemRequest = new CreateOrderItemRequest(2L, 2);
                CreateOrderRequest orderRequest = new CreateOrderRequest(1L, List.of(itemRequest));
                // customer exists
                when(customerRepository.findById(1L)).thenReturn(Optional.of(customer));
                // return empty indicating that product with specified id doesn't exist.
                when(productRepository.findById(2L)).thenReturn(Optional.empty());

                // product with id 2 doesn't exist so an exception must be thrown
                // Act + Assert
                ProductNotFoundException exception = assertThrows(ProductNotFoundException.class,
                                () -> orderService.createOrder(orderRequest));
                assertEquals("Product with id 2 doesn't exist", exception.getMessage());
                // check DB calls made: customer validation, product validation must be made no
                // order save or orderItems save
                verify(customerRepository, times(1)).findById(1L);
                verify(productRepository, times(1)).findById(2L);
                verify(orderRepository, never()).save(any(Order.class));
                verify(orderItemRepository, never()).saveAll(anyList());

        }

        @Test
        void createOrder_shouldThrowWhenProductIsInactive() {
                // Arrange
                Customer customer = new Customer();
                customer.setId(1L);
                customer.setActive(true);

                Product product = new Product();
                // set the id, active as false as these are the only attibutes that we are
                // testing in this scenario
                product.setId(2L);
                product.setActive(false);

                CreateOrderItemRequest itemRequest = new CreateOrderItemRequest(2L, 5);
                CreateOrderRequest orderRequest = new CreateOrderRequest(1L, List.of(itemRequest));

                when(customerRepository.findById(1L)).thenReturn(Optional.of(customer));
                when(productRepository.findById(2L)).thenReturn(Optional.of(product));

                // Act + Assert
                ProductInactiveException exception = assertThrows(ProductInactiveException.class,
                                () -> orderService.createOrder(orderRequest));
                assertEquals("Product with id 2 is inactive", exception.getMessage());
                verify(customerRepository, times(1)).findById(1L);
                verify(productRepository, times(1)).findById(2L);
                verify(orderRepository, never()).save(any(Order.class));
                verify(orderItemRepository, never()).saveAll(anyList());
        }

        @Test
        void createOrder_shouldThrowWhenStockIsInsufficient() {
                // Arrange
                Customer customer = new Customer();
                customer.setId(1L);
                customer.setActive(true);

                Product product = new Product();
                product.setId(2L);
                product.setActive(true);
                product.setStockQuantity(3);
                product.setName("Wireless Mouse");

                // Requested quantity is greater than avbl stock, so an exception will be thrown
                CreateOrderItemRequest itemRequest = new CreateOrderItemRequest(2L, 5);
                CreateOrderRequest orderRequest = new CreateOrderRequest(1L, List.of(itemRequest));

                // set DB interactions
                when(customerRepository.findById(1L)).thenReturn(Optional.of(customer));
                when(productRepository.findById(2L)).thenReturn(Optional.of(product));

                // Act + Assert
                InsufficientStockException exception = assertThrows(InsufficientStockException.class,
                                () -> orderService.createOrder(orderRequest));
                assertEquals("Insufficient stock for product: Wireless Mouse", exception.getMessage());
                // DB interactions
                verify(customerRepository, times(1)).findById(1L);
                verify(productRepository, times(1)).findById(2L);
                verify(orderRepository, never()).save(any(Order.class));
                verify(orderItemRepository, never()).saveAll(anyList());
        }

        @Test
        void createOrder_shouldMergeDuplicateProducts() {
                // In order to confirm that merge happened, we can verify the productDB calls
                // there shouldn't be separate calls i.e even if the request has [{productId: 2,
                // quantity: 3}, {productId: 2, quantity: 2}] we are mergining them into one
                // before processing, so there should be one DB Call to productDB.

                // Arrange
                Customer customer = new Customer();
                customer.setId(1L);
                customer.setActive(true);

                Product product = new Product();
                product.setId(2L);
                product.setPrice(new BigDecimal("20.99"));
                product.setStockQuantity(10);
                product.setActive(true);

                CreateOrderItemRequest itemRequest1 = new CreateOrderItemRequest(2L, 3);
                CreateOrderItemRequest itemRequest2 = new CreateOrderItemRequest(2L, 2);
                CreateOrderRequest orderRequest = new CreateOrderRequest(1L, List.of(itemRequest1, itemRequest2));

                when(customerRepository.findById(1L)).thenReturn(Optional.of(customer));
                when(productRepository.findById(2L)).thenReturn(Optional.of(product));

                when(orderRepository.save(any(Order.class))).thenAnswer(invocation -> {
                        Order order = invocation.getArgument(0);
                        order.setId(100L); // as we don't have any DB here to generate orderId we are doing this
                                           // manually
                        // and then return the order
                        return order;
                });
                when(orderItemRepository.saveAll(anyList())).thenAnswer(invocation -> {
                        // Same with orderItems while saving we need the id which is generated by DB.
                        // The orderItems has only one items if it has multiple items then we need a
                        // loop and assign id to each orderItem.
                        List<OrderItem> orderItems = invocation.getArgument(0);
                        orderItems.get(0).setId(1L);
                        return orderItems;
                });

                // Act
                OrderResponse response = orderService.createOrder(orderRequest);

                // Assert
                assertEquals(1, response.getItems().size());
                assertEquals(5, response.getItems().get(0).getQuantity());
                assertEquals(new BigDecimal("104.95"), response.getItems().get(0).getLineTotal());
                assertEquals(new BigDecimal("104.95"), response.getTotalAmount());
                assertEquals(5, product.getStockQuantity());
                assertEquals(2L, response.getItems().get(0).getProductId());
                // DB calls
                verify(customerRepository, times(1)).findById(1L);
                // Confirms duplicate product Ids were merged before product lookup
                verify(productRepository, times(1)).findById(2L);
                verify(orderRepository, times(1)).save(any(Order.class));
                verify(orderItemRepository, times(1)).saveAll(anyList());
        }

        @Test
        void updateOrderStatus_shouldUpdateStatusSuccessfully() {
                // Arrange
                Customer customer = new Customer();
                customer.setId(1L);

                Order order = new Order();
                order.setId(4L);
                order.setOrderItems(new ArrayList<>());
                order.setStatus(OrderStatus.CREATED);
                order.setCustomer(customer);

                when(orderRepository.findById(4L)).thenReturn(Optional.of(order));

                // Create UpdateOrderStatusRequest
                UpdateOrderStatusRequest request = new UpdateOrderStatusRequest();
                request.setStatus(OrderStatus.PROCESSING);

                // Act
                OrderResponse response = orderService.updateOrderStatus(4L, request);

                // Assert
                assertEquals(OrderStatus.PROCESSING, response.getStatus());
                assertEquals(OrderStatus.PROCESSING, order.getStatus());
                assertEquals(4L, response.getId());
                assertEquals(1L, response.getCustomerId());
                verify(orderRepository, times(1)).findById(4L);
                // Since in service class we removed explicit save() call after modifying the
                // entity and relied on JPA dirty checking since the method is annotated with
                // @Transactional, you should not verify save() here.
        }

        @Test
        void updateOrderStatus_shouldThrowWhenTransitionIsInvalid() {
                // This scenario try to change it from PROCESSING to DELIVERED and expect an
                // exception then the transition is not allowed (exception is thrown) and
                // orderStatus remains PROCESSING

                // Arrange
                Customer customer = new Customer();
                customer.setId(1L);

                Order order = new Order();
                order.setStatus(OrderStatus.PROCESSING);
                order.setId(5L);

                UpdateOrderStatusRequest request = new UpdateOrderStatusRequest();
                request.setStatus(OrderStatus.DELIVERED);

                when(orderRepository.findById(5L)).thenReturn(Optional.of(order));

                // Act + Assert
                OrderStatusTransitionNotAllowedException exception = assertThrows(
                                OrderStatusTransitionNotAllowedException.class,
                                // Without lambda expression, the function is called immediately and an
                                // exception is thrown causing the function to crash. Wehn used in a lambda
                                // expression, it wraps the method call in a small object called Executable and
                                // executes the method call in a try-catch block allowing it to handle and
                                // assert the exception
                                () -> orderService.updateOrderStatus(5L, request));
                assertEquals("Order transition from " + order.getStatus()
                                + " to " + request.getStatus()
                                + " for order id " + order.getId()
                                + " is not allowed", exception.getMessage());
                assertEquals(OrderStatus.PROCESSING, order.getStatus());
                verify(orderRepository, times(1)).findById(5L);
                verify(orderRepository, never()).save(any(Order.class)); // JPA Dirty checking handles the saving
                                                                         // (identifies any changes to the entity and
                                                                         // save them as part of transaction)

        }

        @Test
        void updateOrderStatus_shouldThrowWhenOrderNotFound() {
                // Arrange
                UpdateOrderStatusRequest request = new UpdateOrderStatusRequest();
                // setting status is not relevant as exception will be throw if order doesn't
                // exist.

                when(orderRepository.findById(99L)).thenReturn(Optional.empty());
                // Act + Assert
                OrderNotFoundException exception = assertThrows(OrderNotFoundException.class,
                                () -> orderService.updateOrderStatus(99L, request));
                assertEquals("Order with id 99 not found", exception.getMessage());
                verify(orderRepository, times(1)).findById(99L);
                verify(orderRepository, never()).save(any(Order.class));
        }

        @Test
        void updateOrderStatus_shouldRestoreStockWhenCancelled() {
                // Arrange
                Product product = new Product();
                product.setId(11L);
                product.setStockQuantity(10); // Curret stock

                Customer customer = new Customer();
                customer.setId(1L);

                OrderItem item = new OrderItem();
                item.setProduct(product);
                item.setQuantity(5);
                item.setUnitPrice(new BigDecimal("10.99"));

                Order order = new Order();
                order.setId(5L);
                order.setStatus(OrderStatus.PROCESSING); // PROCESSING -> CANCELLED
                order.setCustomer(customer);
                order.setOrderItems(List.of(item));

                UpdateOrderStatusRequest request = new UpdateOrderStatusRequest();
                request.setStatus(OrderStatus.CANCELLED);

                when(orderRepository.findById(5L)).thenReturn(Optional.of(order));

                // Act
                OrderResponse response = orderService.updateOrderStatus(5L, request);

                // Assert
                assertEquals(OrderStatus.CANCELLED, order.getStatus());
                assertEquals(OrderStatus.CANCELLED, response.getStatus());
                assertEquals(15, product.getStockQuantity()); // Stock quantity must be restored in actual product
                                                              // entity.
                verify(orderRepository, times(1)).findById(5L);
                // System.out.println("Response toString(): " + response);
        }

}
