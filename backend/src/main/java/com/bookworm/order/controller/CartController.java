package com.bookworm.order.controller;

import com.bookworm.catalog.dto.CatalogDtos.ProductSummary;
import com.bookworm.order.dto.OrderDtos.AddFromOrderResult;
import com.bookworm.order.dto.OrderDtos.ApplyCouponRequest;
import com.bookworm.order.dto.OrderDtos.Cart;
import com.bookworm.order.dto.OrderDtos.CartItemAddRequest;
import com.bookworm.order.dto.OrderDtos.CartItemUpdateRequest;
import com.bookworm.order.dto.OrderDtos.CartSummary;
import com.bookworm.order.service.CartService;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class CartController {

    private final CartService service;

    public CartController(CartService service) {
        this.service = service;
    }

    @GetMapping("/cart")
    public Cart cart() {
        return service.getCart();
    }

    @PostMapping("/cart/items")
    public Cart addItem(@Valid @RequestBody CartItemAddRequest request) {
        return service.addItem(request);
    }

    @PatchMapping("/cart/items/{itemId}")
    public Cart updateItem(@PathVariable long itemId, @Valid @RequestBody CartItemUpdateRequest request) {
        return service.updateItem(itemId, request);
    }

    @DeleteMapping("/cart/items/{itemId}")
    public Cart removeItem(@PathVariable long itemId) {
        return service.removeItem(itemId);
    }

    @PostMapping("/cart/items/from-order/{orderId}")
    public AddFromOrderResult addFromOrder(@PathVariable long orderId) {
        return service.addFromOrder(orderId);
    }

    @PutMapping("/cart/coupon")
    public CartSummary applyCoupon(@Valid @RequestBody ApplyCouponRequest request) {
        return service.applyCoupon(request.code());
    }

    @DeleteMapping("/cart/coupon")
    public CartSummary removeCoupon() {
        return service.removeCoupon();
    }

    @GetMapping("/cart/summary")
    public CartSummary summary(@RequestParam(required = false) Long addressId) {
        return service.summary(addressId);
    }

    @GetMapping("/cart/recommendations")
    public List<ProductSummary> recommendations(@RequestParam(required = false) Integer limit) {
        return service.recommendations(limit);
    }
}
