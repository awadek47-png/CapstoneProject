package com.bookworm.member.controller;

import com.bookworm.member.dto.MemberDtos.Address;
import com.bookworm.member.dto.MemberDtos.AddressRequest;
import com.bookworm.member.dto.MemberDtos.MemberProfile;
import com.bookworm.member.dto.MemberDtos.ProfileUpdateRequest;
import com.bookworm.member.dto.MemberDtos.Wishlist;
import com.bookworm.member.service.MemberService;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class MemberController {

    private final MemberService service;

    public MemberController(MemberService service) {
        this.service = service;
    }

    @GetMapping("/members/me")
    public MemberProfile me() {
        return service.me();
    }

    @PutMapping("/members/me")
    public MemberProfile updateMe(@Valid @RequestBody ProfileUpdateRequest request) {
        return service.updateMe(request);
    }

    @GetMapping("/members/me/addresses")
    public List<Address> listAddresses() {
        return service.listAddresses();
    }

    @PostMapping("/members/me/addresses")
    public ResponseEntity<Address> createAddress(@Valid @RequestBody AddressRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(service.createAddress(request));
    }

    @GetMapping("/members/me/addresses/{addressId}")
    public Address getAddress(@PathVariable long addressId) {
        return service.getAddress(addressId);
    }

    @PutMapping("/members/me/addresses/{addressId}")
    public Address updateAddress(@PathVariable long addressId, @Valid @RequestBody AddressRequest request) {
        return service.updateAddress(addressId, request);
    }

    @DeleteMapping("/members/me/addresses/{addressId}")
    public ResponseEntity<Void> deleteAddress(@PathVariable long addressId) {
        service.deleteAddress(addressId);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/wishlist")
    public Wishlist wishlist() {
        return service.wishlist();
    }

    @PutMapping("/wishlist/items/{productId}")
    public ResponseEntity<Void> addWishlistItem(@PathVariable long productId) {
        service.addToWishlist(productId);
        return ResponseEntity.noContent().build();
    }

    @DeleteMapping("/wishlist/items/{productId}")
    public ResponseEntity<Void> removeWishlistItem(@PathVariable long productId) {
        service.removeFromWishlist(productId);
        return ResponseEntity.noContent().build();
    }
}
