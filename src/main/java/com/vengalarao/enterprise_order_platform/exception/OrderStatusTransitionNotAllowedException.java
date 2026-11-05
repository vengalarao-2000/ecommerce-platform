package com.vengalarao.enterprise_order_platform.exception;

public class OrderStatusTransitionNotAllowedException extends RuntimeException{
    public OrderStatusTransitionNotAllowedException(String message) {
        super(message);
    }
}
