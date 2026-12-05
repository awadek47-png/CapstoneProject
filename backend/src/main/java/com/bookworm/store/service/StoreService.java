package com.bookworm.store.service;

import com.bookworm.common.ApiException;
import com.bookworm.common.ErrorDetail;
import com.bookworm.store.dto.StoreDtos.Catalog;
import com.bookworm.store.dto.StoreDtos.CatalogCreateRequest;
import com.bookworm.store.dto.StoreDtos.CatalogUpdateRequest;
import com.bookworm.store.dto.StoreDtos.Store;
import com.bookworm.store.dto.StoreDtos.StoreCreateRequest;
import com.bookworm.store.dto.StoreDtos.StorePolicy;
import com.bookworm.store.dto.StoreDtos.StorePolicyCreateRequest;
import com.bookworm.store.dto.StoreDtos.StorePolicyInput;
import com.bookworm.store.dto.StoreDtos.StoreUpdateRequest;
import com.bookworm.store.repository.StoreRepository;
import java.math.BigDecimal;
import java.util.List;
import java.util.Set;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Store administration (ADMIN only, enforced by the filter chain on /admin/**) and public store policies. */
@Service
public class StoreService {

    private static final Set<String> STORE_STATUSES = Set.of("ACTIVE", "INACTIVE", "DISABLED");
    private static final Set<String> POLICY_TYPES = Set.of("RETURN", "SHIPPING", "PRIVACY");

    private final StoreRepository stores;

    public StoreService(StoreRepository stores) {
        this.stores = stores;
    }

    // ---------------------------------------------------------------- public

    @Transactional(readOnly = true)
    public List<StorePolicy> publicPolicies(long storeId) {
        requireStore(storeId);
        return stores.listPolicies(storeId, true);
    }

    // ----------------------------------------------------------------- stores

    @Transactional(readOnly = true)
    public List<Store> listStores() {
        return stores.listStores();
    }

    @Transactional(readOnly = true)
    public Store getStore(long id) {
        return requireStore(id);
    }

    @Transactional
    public Store createStore(StoreCreateRequest r) {
        String code = r.code().trim().toUpperCase();
        if (stores.storeCodeExists(code)) {
            throw ApiException.conflict("CONFLICT", "Store code " + code + " already exists");
        }
        long id = stores.insertStore(code, r.name().trim(), r.currency() == null ? "INR" : r.currency().toUpperCase(),
                r.taxRatePct() == null ? BigDecimal.ZERO : r.taxRatePct());
        return requireStore(id);
    }

    @Transactional
    public Store updateStore(long id, StoreUpdateRequest r) {
        requireStore(id);
        if (!STORE_STATUSES.contains(r.status())) {
            throw ApiException.badRequest("status", "must be one of " + STORE_STATUSES);
        }
        stores.updateStore(id, r.name().trim(), r.taxRatePct(), r.status());
        return requireStore(id);
    }

    // --------------------------------------------------------------- catalogs

    @Transactional(readOnly = true)
    public List<Catalog> listCatalogs(long storeId) {
        requireStore(storeId);
        return stores.listCatalogs(storeId);
    }

    @Transactional
    public Catalog createCatalog(long storeId, CatalogCreateRequest r) {
        requireStore(storeId);
        List<String> ents = entitlements(r.entitlements());
        if (stores.catalogCodeExists(storeId, r.code())) {
            throw ApiException.conflict("CONFLICT", "Catalog code " + r.code() + " already exists in this store");
        }
        long id = stores.insertCatalog(storeId, r.code().trim(), r.name().trim(), r.isActive());
        stores.replaceCatalogEntitlements(id, ents);
        return stores.findCatalog(id).orElseThrow();
    }

    @Transactional
    public Catalog updateCatalog(long id, CatalogUpdateRequest r) {
        stores.findCatalog(id).orElseThrow(() -> ApiException.notFound("Catalog", id));
        List<String> ents = entitlements(r.entitlements());
        stores.updateCatalog(id, r.name().trim(), r.isActive());
        if (r.entitlements() != null) {
            stores.replaceCatalogEntitlements(id, ents);
        }
        return stores.findCatalog(id).orElseThrow();
    }

    private List<String> entitlements(List<String> codes) {
        List<String> list = codes == null ? List.of() : codes.stream().distinct().toList();
        if (stores.countEntitlements(list) != list.size()) {
            throw ApiException.badRequest("Request validation failed",
                    List.of(new ErrorDetail("entitlements", "contains an unknown entitlement code")));
        }
        return list;
    }

    // --------------------------------------------------------------- policies

    @Transactional(readOnly = true)
    public List<StorePolicy> listPolicies(long storeId) {
        requireStore(storeId);
        return stores.listPolicies(storeId, false);
    }

    @Transactional
    public StorePolicy createPolicy(long storeId, StorePolicyCreateRequest r) {
        requireStore(storeId);
        if (!POLICY_TYPES.contains(r.policyType())) {
            throw ApiException.badRequest("policyType", "must be one of " + POLICY_TYPES);
        }
        if (stores.policyExists(storeId, r.policyType())) {
            throw ApiException.conflict("CONFLICT", "A " + r.policyType() + " policy already exists for this store");
        }
        long id = stores.insertPolicy(storeId, r.policyType(), r.title().trim(), r.body(), r.returnWindowDays(),
                r.isActive() == null || r.isActive());
        return stores.findPolicy(id).orElseThrow();
    }

    @Transactional
    public StorePolicy updatePolicy(long id, StorePolicyInput r) {
        StorePolicy existing = stores.findPolicy(id).orElseThrow(() -> ApiException.notFound("Policy", id));
        stores.updatePolicy(id, r.title().trim(), r.body(), r.returnWindowDays(),
                r.isActive() == null ? existing.isActive() : r.isActive());
        return stores.findPolicy(id).orElseThrow();
    }

    private Store requireStore(long id) {
        return stores.findStore(id).orElseThrow(() -> ApiException.notFound("Store", id));
    }
}
