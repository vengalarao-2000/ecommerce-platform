package com.vengalarao.enterprise_order_platform.dto;

import com.vengalarao.enterprise_order_platform.entity.OrderStatus;

import jakarta.validation.constraints.NotNull;

public class UpdateOrderStatusRequest {
    //Using OrderStatus is fine, Jackson converts "status": "PROCESSING" to OrderStatus.PROCESSING
    @NotNull 
    private OrderStatus status;

    public UpdateOrderStatusRequest() {

    }

    public UpdateOrderStatusRequest(OrderStatus status) {
        this.status = status;
    }

    public OrderStatus getStatus() {
        return status;
    }

    public void setStatus(OrderStatus status) {
        this.status = status;
    }

    
}
