package com.vengalarao.enterprise_order_platform.repository;

import java.util.List;
import java.util.Optional;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.vengalarao.enterprise_order_platform.entity.Order;
import com.vengalarao.enterprise_order_platform.entity.OrderStatus;

public interface OrderRepository extends JpaRepository<Order, Long> {
    //Custom JPQL, to fetch orderItems, Product along with order.
    //Below is not good for pagination as when left join is used if there are 2 orders with 2, 3 order_items respectively then pagination of 5 orders will treat this joined table rows instead of actual orders. So, creating another method findAllWithDetailsByIds(List<Long> ids)
/*     @Query("""
        SELECT DISTINCT o
        FROM Order o
        LEFT JOIN FETCH o.customer
        LEFT JOIN FETCH o.orderItems oi
        LEFT JOIN FETCH oi.product
        """)
    List<Order> findAllWithDetails(); */

    //Similar to all orders, even for singlr order fetch we'll write custom JPQL to optimize the # of queries that hibernate writes.
    @Query("""
        SELECT DISTINCT o
        FROM Order o
        LEFT JOIN FETCH o.customer
        LEFT JOIN FETCH o.orderItems oi
        LEFT JOIN FETCH oi.product
        WHERE o.id = :id
        """)
    Optional<Order> findByIdWithDetails(@Param("id") Long id);

    @Query("""
        SELECT DISTINCT o
        FROM Order o
        LEFT JOIN FETCH o.customer
        LEFT JOIN FETCH o.orderItems oi
        LEFT JOIN FETCH oi.product
        WHERE o.id IN :ids
    """)
    List<Order> findAllWithDetailsByIds(@Param("ids") List<Long> ids);

    @Query("""
        SELECT o.id
        FROM Order o
        """)
    Page<Long> findOrderIds(Pageable page);

    //Fetch all Orders associated with a customer Id.
    @Query("""
        SELECT DISTINCT o
        FROM Order o
        LEFT JOIN FETCH o.customer
        LEFT JOIN FETCH o.orderItems oi
        LEFT JOIN FETCH oi.product
        where o.customer.id = :customerId
    """)
    //FROM Order o As this is JPQL, we need use entity names as table names.
    //where o.customer.id = :customerId accessing customer id within an order.
    List<Order> findByCustomerIdWithDetails(@Param("customerId") Long customerId);

    //Fetch all Orders by status
    @Query("""
        SELECT o
        FROM Order o
        LEFT JOIN FETCH o.customer
        LEFT JOIN FETCH o.orderItems oi
        LEFT JOIN FETCH oi.product
        WHERE o.status = :status
        """)
    List<Order> findByStatusWithDetails(@Param("status") OrderStatus status);
}
