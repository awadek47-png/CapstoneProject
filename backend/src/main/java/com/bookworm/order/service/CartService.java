package com.bookworm.order.service;

import com.bookworm.catalog.dto.CatalogDtos.ProductSummary;
import com.bookworm.catalog.repository.CatalogRepository;
import com.bookworm.catalog.repository.CatalogRepository.ProductRow;
import com.bookworm.catalog.service.CatalogService;
import com.bookworm.catalog.service.Entitlements;
import com.bookworm.catalog.service.RecommendationService;
import com.bookworm.common.ApiException;
import com.bookworm.common.Money;
import com.bookworm.common.Paging;
import com.bookworm.member.dto.MemberDtos.Address;
import com.bookworm.member.repository.AddressRepository;
import com.bookworm.order.dto.OrderDtos.AddFromOrderResult;
import com.bookworm.order.dto.OrderDtos.Cart;
import com.bookworm.order.dto.OrderDtos.CartItem;
import com.bookworm.order.dto.OrderDtos.CartItemAddRequest;
import com.bookworm.order.dto.OrderDtos.CartItemUpdateRequest;
import com.bookworm.order.dto.OrderDtos.CartSummary;
import com.bookworm.order.dto.OrderDtos.OrderItem;
import com.bookworm.order.dto.OrderDtos.SkippedItem;
import com.bookworm.order.repository.CartRepository;
import com.bookworm.order.repository.CartRepository.CartLine;
import com.bookworm.order.repository.OrderRepository;
import com.bookworm.order.service.PricingCalculator.CouponTerms;
import com.bookworm.order.service.PricingCalculator.Pricing;
import com.bookworm.security.AuthUser;
import com.bookworm.security.CurrentUser;
import com.bookworm.shipping.service.ShippingService;
import com.bookworm.store.dto.StoreDtos.Store;
import com.bookworm.store.repository.StoreRepository;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Cart lines, coupon, price summary, recommendations and Buy It Again (add-from-order). */
@Service
public class CartService {

    private final CartRepository carts;
    private final CatalogRepository catalogRepo;
    private final CatalogService catalog;
    private final Entitlements entitlements;
    private final RecommendationService recommendations;
    private final OrderRepository orders;
    private final AddressRepository addresses;
    private final StoreRepository stores;
    private final ShippingService shipping;
    private final Clock clock;

    public CartService(CartRepository carts, CatalogRepository catalogRepo, CatalogService catalog,
                       Entitlements entitlements, RecommendationService recommendations, OrderRepository orders,
                       AddressRepository addresses, StoreRepository stores, ShippingService shipping, Clock clock) {
        this.carts = carts;
        this.catalogRepo = catalogRepo;
        this.catalog = catalog;
        this.entitlements = entitlements;
        this.recommendations = recommendations;
        this.orders = orders;
        this.addresses = addresses;
        this.stores = stores;
        this.shipping = shipping;
        this.clock = clock;
    }

    // --------------------------------------------------------------------- cart

    @Transactional
    public Cart getCart() {
        return cartOf(CurrentUser.session().memberId());
    }

    @Transactional
    public Cart addItem(CartItemAddRequest r) {
        AuthUser user = CurrentUser.session();
        int quantity = r.quantity() == null ? 1 : r.quantity();
        ProductRow product = catalogRepo.findVisible(r.productId(), entitlements.current())
                .orElseThrow(() -> ApiException.notFound("Product", r.productId()));
        long cartId = carts.cartId(user.memberId());
        int existing = carts.lines(cartId).stream().filter(l -> l.productId() == product.id())
                .mapToInt(CartLine::quantity).sum();
        requireStock(product, Math.min(existing + quantity, 99));
        carts.addOrMerge(cartId, product.id(), quantity);
        return cartOf(user.memberId());
    }

    @Transactional
    public Cart updateItem(long itemId, CartItemUpdateRequest r) {
        AuthUser user = CurrentUser.session();
        long cartId = carts.cartId(user.memberId());
        CartLine line = carts.findLine(cartId, itemId).orElseThrow(() -> ApiException.notFound("Cart item", itemId));
        ProductRow product = catalogRepo.findByIds(List.of(line.productId())).get(0);
        requireStock(product, r.quantity());
        carts.setQuantity(line.id(), r.quantity());
        return cartOf(user.memberId());
    }

    @Transactional
    public Cart removeItem(long itemId) {
        AuthUser user = CurrentUser.session();
        long cartId = carts.cartId(user.memberId());
        carts.findLine(cartId, itemId).orElseThrow(() -> ApiException.notFound("Cart item", itemId));
        carts.deleteLine(cartId, itemId);
        return cartOf(user.memberId());
    }

    private static void requireStock(ProductRow product, int quantity) {
        if (!product.available() || (product.stockQty() != null && quantity > product.stockQty())) {
            throw ApiException.conflict("OUT_OF_STOCK", "'" + product.title() + "' is out of stock");
        }
    }

    private Cart cartOf(long memberId) {
        long cartId = carts.cartId(memberId);
        List<CartLine> lines = carts.lines(cartId);
        Map<Long, ProductSummary> products = catalog.summariesById(lines.stream().map(CartLine::productId).toList());
        List<CartItem> items = new ArrayList<>();
        int count = 0;
        for (CartLine l : lines) {
            ProductSummary p = products.get(l.productId());
            items.add(new CartItem(l.id(), p, l.quantity(), p.price(),
                    Money.round(p.price().multiply(BigDecimal.valueOf(l.quantity())))));
            count += l.quantity();
        }
        return new Cart(items, count, carts.appliedCoupon(cartId).map(CouponTerms::code).orElse(null));
    }

    // ------------------------------------------------------------------- coupon

    @Transactional
    public CartSummary applyCoupon(String rawCode) {
        AuthUser user = CurrentUser.session();
        String code = rawCode.trim().toUpperCase();
        long cartId = carts.cartId(user.memberId());
        BigDecimal subtotal = subtotal(cartId);
        if (carts.lines(cartId).isEmpty()) {
            throw ApiException.unprocessable("CART_EMPTY", "Add books to the cart before applying a coupon");
        }
        CouponTerms coupon = carts.findCoupon(code)
                .orElseThrow(() -> PricingCalculator.invalid(code, "unknown or inactive coupon"));
        PricingCalculator.couponDiscount(coupon, subtotal, Instant.now(clock));
        carts.setCoupon(cartId, coupon.id());
        return summaryFor(user.memberId(), null);
    }

    @Transactional
    public CartSummary removeCoupon() {
        AuthUser user = CurrentUser.session();
        carts.setCoupon(carts.cartId(user.memberId()), null);
        return summaryFor(user.memberId(), null);
    }

    // ------------------------------------------------------------------ summary

    /** Not read-only: a coupon that no longer applies (e.g. below its minimum) is dropped from the cart. */
    @Transactional
    public CartSummary summary(Long addressId) {
        AuthUser user = CurrentUser.session();
        return summaryFor(user.memberId(), addressId);
    }

    CartSummary summaryFor(long memberId, Long addressId) {
        String state = null;
        if (addressId != null) {
            Address a = addresses.findActive(addressId, memberId)
                    .orElseThrow(() -> ApiException.notFound("Address", addressId));
            state = a.state();
        }
        long cartId = carts.cartId(memberId);
        List<CartLine> lines = carts.lines(cartId);
        Priced priced = price(cartId, lines);
        Store store = stores.primaryStore();
        return new CartSummary(lines.stream().mapToInt(CartLine::quantity).sum(), priced.pricing().subtotal(),
                priced.couponCode(), priced.pricing().couponDiscount(), priced.pricing().taxRatePct(),
                priced.pricing().taxAmount(), 0, priced.pricing().totalAmount(), store.currency(),
                shipping.deliveryBy(state));
    }

    /** Pricing of the cart at current prices with the applied coupon (dropped when it is no longer valid). */
    public record Priced(Pricing pricing, CouponTerms coupon, String couponCode) {
    }

    public Priced price(long cartId, List<CartLine> lines) {
        BigDecimal subtotal = subtotal(cartId, lines);
        Optional<CouponTerms> applied = carts.appliedCoupon(cartId);
        BigDecimal discount = BigDecimal.ZERO;
        CouponTerms coupon = null;
        if (applied.isPresent()) {
            try {
                discount = PricingCalculator.couponDiscount(applied.get(), subtotal, Instant.now(clock));
                coupon = applied.get();
            } catch (ApiException e) {
                carts.setCoupon(cartId, null);
            }
        }
        Pricing pricing = PricingCalculator.price(subtotal, discount, stores.primaryStore().taxRatePct());
        return new Priced(pricing, coupon, coupon == null ? null : coupon.code());
    }

    private BigDecimal subtotal(long cartId) {
        return subtotal(cartId, carts.lines(cartId));
    }

    private BigDecimal subtotal(long cartId, List<CartLine> lines) {
        Map<Long, ProductRow> products = CatalogRepository.byId(
                catalogRepo.findByIds(lines.stream().map(CartLine::productId).toList()));
        BigDecimal sum = BigDecimal.ZERO;
        for (CartLine l : lines) {
            sum = sum.add(products.get(l.productId()).price().multiply(BigDecimal.valueOf(l.quantity())));
        }
        return Money.round(sum);
    }

    // ---------------------------------------------------------- recommendations

    @Transactional
    public List<ProductSummary> recommendations(Integer limitParam) {
        int limit = Paging.limit(limitParam);
        AuthUser user = CurrentUser.session();
        List<Long> cartProducts = carts.lines(carts.cartId(user.memberId())).stream().map(CartLine::productId)
                .toList();
        Long memberId = user.guest() ? null : user.memberId();
        return catalog.toSummaries(recommendations.recommend(memberId, cartProducts, entitlements.current(), limit));
    }

    // ------------------------------------------------------------ buy it again

    /** Re-adds every still-available item of a past order at the current price; others are reported as skipped. */
    @Transactional
    public AddFromOrderResult addFromOrder(long orderId) {
        AuthUser user = CurrentUser.session();
        orders.findOwned(orderId, user.memberId()).orElseThrow(() -> ApiException.notFound("Order", orderId));
        Set<String> ents = entitlements.current();
        long cartId = carts.cartId(user.memberId());
        List<SkippedItem> skipped = new ArrayList<>();
        for (OrderItem item : orders.items(orderId)) {
            Optional<ProductRow> visible = catalogRepo.findVisible(item.productId(), ents);
            if (visible.isEmpty()) {
                boolean entitledButInactive = catalogRepo.findByIds(List.of(item.productId())).stream()
                        .anyMatch(p -> "ACTIVE".equals(p.status()));
                skipped.add(new SkippedItem(item.productId(), item.productTitle(),
                        entitledButInactive ? "NOT_ENTITLED" : "UNAVAILABLE"));
                continue;
            }
            ProductRow p = visible.get();
            int existing = carts.lines(cartId).stream().filter(l -> l.productId() == p.id())
                    .mapToInt(CartLine::quantity).sum();
            if (!p.available() || (p.stockQty() != null && existing + item.quantity() > p.stockQty())) {
                skipped.add(new SkippedItem(p.id(), item.productTitle(), "OUT_OF_STOCK"));
                continue;
            }
            carts.addOrMerge(cartId, p.id(), item.quantity());
        }
        return new AddFromOrderResult(cartOf(user.memberId()), skipped);
    }

    /** Today in store time (exposed for order creation date part). */
    LocalDate today() {
        return LocalDate.now(clock);
    }
}
