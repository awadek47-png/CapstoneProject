package com.bookworm.store.controller;

import com.bookworm.store.dto.StoreDtos.Catalog;
import com.bookworm.store.dto.StoreDtos.CatalogCreateRequest;
import com.bookworm.store.dto.StoreDtos.CatalogUpdateRequest;
import com.bookworm.store.dto.StoreDtos.Store;
import com.bookworm.store.dto.StoreDtos.StoreCreateRequest;
import com.bookworm.store.dto.StoreDtos.StorePolicy;
import com.bookworm.store.dto.StoreDtos.StorePolicyCreateRequest;
import com.bookworm.store.dto.StoreDtos.StorePolicyInput;
import com.bookworm.store.dto.StoreDtos.StoreUpdateRequest;
import com.bookworm.store.service.StoreService;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class StoreController {

    private final StoreService service;

    public StoreController(StoreService service) {
        this.service = service;
    }

    @GetMapping("/stores/{storeId}/policies")
    public List<StorePolicy> publicPolicies(@PathVariable long storeId) {
        return service.publicPolicies(storeId);
    }

    @GetMapping("/admin/stores")
    public List<Store> listStores() {
        return service.listStores();
    }

    @PostMapping("/admin/stores")
    public ResponseEntity<Store> createStore(@Valid @RequestBody StoreCreateRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(service.createStore(request));
    }

    @GetMapping("/admin/stores/{storeId}")
    public Store getStore(@PathVariable long storeId) {
        return service.getStore(storeId);
    }

    @PutMapping("/admin/stores/{storeId}")
    public Store updateStore(@PathVariable long storeId, @Valid @RequestBody StoreUpdateRequest request) {
        return service.updateStore(storeId, request);
    }

    @GetMapping("/admin/stores/{storeId}/catalogs")
    public List<Catalog> listCatalogs(@PathVariable long storeId) {
        return service.listCatalogs(storeId);
    }

    @PostMapping("/admin/stores/{storeId}/catalogs")
    public ResponseEntity<Catalog> createCatalog(@PathVariable long storeId,
                                                 @Valid @RequestBody CatalogCreateRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(service.createCatalog(storeId, request));
    }

    @PutMapping("/admin/catalogs/{catalogId}")
    public Catalog updateCatalog(@PathVariable long catalogId, @Valid @RequestBody CatalogUpdateRequest request) {
        return service.updateCatalog(catalogId, request);
    }

    @GetMapping("/admin/stores/{storeId}/policies")
    public List<StorePolicy> listPolicies(@PathVariable long storeId) {
        return service.listPolicies(storeId);
    }

    @PostMapping("/admin/stores/{storeId}/policies")
    public ResponseEntity<StorePolicy> createPolicy(@PathVariable long storeId,
                                                    @Valid @RequestBody StorePolicyCreateRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(service.createPolicy(storeId, request));
    }

    @PutMapping("/admin/policies/{policyId}")
    public StorePolicy updatePolicy(@PathVariable long policyId, @Valid @RequestBody StorePolicyInput request) {
        return service.updatePolicy(policyId, request);
    }
}
