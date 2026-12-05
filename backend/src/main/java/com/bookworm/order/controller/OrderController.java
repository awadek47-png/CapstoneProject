package com.bookworm.order.controller;

import com.bookworm.common.PageResponse;
import com.bookworm.order.dto.OrderDtos.BuyAgainItem;
import com.bookworm.order.dto.OrderDtos.CancelOrderRequest;
import com.bookworm.order.dto.OrderDtos.CreateOrderRequest;
import com.bookworm.order.dto.OrderDtos.Order;
import com.bookworm.order.dto.OrderDtos.OrderStatusHistoryEntry;
import com.bookworm.order.dto.OrderDtos.OrderSummary;
import com.bookworm.order.dto.OrderDtos.ReturnRequest;
import com.bookworm.order.dto.OrderDtos.ReturnRequestCreate;
import com.bookworm.order.service.OrderService;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class OrderController {

    private final OrderService service;

    public OrderController(OrderService service) {
        this.service = service;
    }

    @PostMapping("/orders")
    public ResponseEntity<Order> create(@Valid @RequestBody CreateOrderRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(service.create(request));
    }

    @GetMapping("/orders")
    public PageResponse<OrderSummary> list(@RequestParam(required = false) String status,
                                           @RequestParam(required = false) Integer page,
                                           @RequestParam(required = false) Integer size) {
        return service.list(status, page, size);
    }

    @GetMapping("/orders/buy-again")
    public PageResponse<BuyAgainItem> buyAgain(@RequestParam(required = false) Integer page,
                                               @RequestParam(required = false) Integer size) {
        return service.buyAgain(page, size);
    }

    @GetMapping("/orders/{orderId}")
    public Order get(@PathVariable long orderId) {
        return service.get(orderId);
    }

    @PostMapping("/orders/{orderId}/cancel")
    public Order cancel(@PathVariable long orderId,
                        @RequestBody(required = false) @Valid CancelOrderRequest request) {
        return service.cancel(orderId, request);
    }

    @PostMapping("/orders/{orderId}/returns")
    public ResponseEntity<List<ReturnRequest>> createReturn(@PathVariable long orderId,
                                                            @Valid @RequestBody ReturnRequestCreate request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(service.createReturn(orderId, request));
    }

    @GetMapping("/orders/{orderId}/returns")
    public List<ReturnRequest> returns(@PathVariable long orderId) {
        return service.listReturns(orderId);
    }

    @GetMapping("/orders/{orderId}/status-history")
    public List<OrderStatusHistoryEntry> statusHistory(@PathVariable long orderId) {
        return service.statusHistory(orderId);
    }
}
