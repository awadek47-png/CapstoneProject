package com.bookworm.catalog.controller;

import com.bookworm.catalog.dto.CatalogDtos.Author;
import com.bookworm.catalog.dto.CatalogDtos.AuthorDetail;
import com.bookworm.catalog.dto.CatalogDtos.Brand;
import com.bookworm.catalog.dto.CatalogDtos.Category;
import com.bookworm.catalog.dto.CatalogDtos.HomeSections;
import com.bookworm.catalog.dto.CatalogDtos.ProductDetail;
import com.bookworm.catalog.dto.CatalogDtos.ProductFormat;
import com.bookworm.catalog.dto.CatalogDtos.ProductSort;
import com.bookworm.catalog.dto.CatalogDtos.ProductSummary;
import com.bookworm.catalog.dto.CatalogDtos.RelationType;
import com.bookworm.catalog.dto.CatalogDtos.Review;
import com.bookworm.catalog.dto.CatalogDtos.ReviewCreateRequest;
import com.bookworm.catalog.service.CatalogService;
import com.bookworm.common.PageResponse;
import jakarta.validation.Valid;
import java.math.BigDecimal;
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
public class CatalogController {

    private final CatalogService service;

    public CatalogController(CatalogService service) {
        this.service = service;
    }

    @GetMapping("/categories")
    public List<Category> categories() {
        return service.categories();
    }

    @GetMapping("/brands")
    public List<Brand> brands() {
        return service.brands();
    }

    @GetMapping("/authors")
    public PageResponse<Author> authors(@RequestParam(required = false) String q,
                                        @RequestParam(required = false) Integer page,
                                        @RequestParam(required = false) Integer size) {
        return service.authors(q, page, size);
    }

    @GetMapping("/authors/{authorId}")
    public AuthorDetail author(@PathVariable long authorId) {
        return service.author(authorId);
    }

    @GetMapping("/products")
    public PageResponse<ProductSummary> search(@RequestParam(required = false) String q,
                                               @RequestParam(required = false) Long category,
                                               @RequestParam(required = false) Long brand,
                                               @RequestParam(required = false) Long author,
                                               @RequestParam(required = false) String language,
                                               @RequestParam(required = false) ProductFormat format,
                                               @RequestParam(required = false) BigDecimal minPrice,
                                               @RequestParam(required = false) BigDecimal maxPrice,
                                               @RequestParam(required = false) ProductSort sort,
                                               @RequestParam(required = false) Integer page,
                                               @RequestParam(required = false) Integer size) {
        return service.search(q, category, brand, author, language, format, minPrice, maxPrice, sort, page, size);
    }

    @GetMapping("/products/{productId}")
    public ProductDetail product(@PathVariable long productId) {
        return service.detail(productId);
    }

    @GetMapping("/products/{productId}/related")
    public List<ProductSummary> related(@PathVariable long productId,
                                        @RequestParam(required = false) RelationType type,
                                        @RequestParam(required = false) Integer limit) {
        return service.related(productId, type, limit);
    }

    @GetMapping("/products/{productId}/reviews")
    public PageResponse<Review> reviews(@PathVariable long productId, @RequestParam(required = false) Integer page,
                                        @RequestParam(required = false) Integer size) {
        return service.reviews(productId, page, size);
    }

    @PostMapping("/products/{productId}/reviews")
    public ResponseEntity<Review> createReview(@PathVariable long productId,
                                               @Valid @RequestBody ReviewCreateRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(service.createReview(productId, request));
    }

    @GetMapping("/home")
    public HomeSections home(@RequestParam(required = false) Integer limit) {
        return service.home(limit);
    }
}
