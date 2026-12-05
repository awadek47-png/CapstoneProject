package com.bookworm.shipping.controller;

import com.bookworm.shipping.dto.ShippingDtos.ReturnShipment;
import com.bookworm.shipping.dto.ShippingDtos.Shipment;
import com.bookworm.shipping.dto.ShippingDtos.ShippingEstimate;
import com.bookworm.shipping.service.ShippingService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class ShippingController {

    private final ShippingService service;

    public ShippingController(ShippingService service) {
        this.service = service;
    }

    @GetMapping("/shipping/estimate")
    public ShippingEstimate estimate(@RequestParam(required = false) String state,
                                     @RequestParam(required = false) String pincode) {
        return service.estimate(state, pincode);
    }

    @GetMapping("/orders/{orderId}/shipment")
    public Shipment orderShipment(@PathVariable long orderId) {
        return service.orderShipment(orderId);
    }

    @GetMapping("/returns/{returnRequestId}/shipment")
    public ReturnShipment returnShipment(@PathVariable long returnRequestId) {
        return service.returnShipment(returnRequestId);
    }
}
