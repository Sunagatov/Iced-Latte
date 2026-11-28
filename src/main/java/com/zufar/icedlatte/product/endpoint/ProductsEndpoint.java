package com.zufar.icedlatte.product.endpoint;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

import jakarta.validation.Valid;

import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

import com.zufar.icedlatte.common.http.ApiPaths;
import com.zufar.icedlatte.openapi.dto.*;
import com.zufar.icedlatte.product.service.ProductFirstPageCache;
import com.zufar.icedlatte.product.service.ProductService;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

@Slf4j
@RestController
@RequiredArgsConstructor
@Validated
@RequestMapping(ProductsEndpoint.PRODUCTS_URL)
public class ProductsEndpoint implements com.zufar.icedlatte.openapi.product.api.ProductApi {

    public static final String PRODUCTS_URL = ApiPaths.PRODUCTS;

    private final ProductService productService;
    private final ProductFirstPageCache firstPageCache;

    @Override
    @GetMapping("/sellers")
    public ResponseEntity<SellersDto> getAllSellers() {
        return ResponseEntity.ok(new SellersDto(productService.getSellerNames()));
    }

    @Override
    @GetMapping("/brands")
    public ResponseEntity<BrandsDto> getAllBrands() {
        return ResponseEntity.ok(new BrandsDto(productService.getBrandNames()));
    }

    @Override
    @GetMapping
    public ResponseEntity<ProductListWithPaginationInfoDto> getProducts(
            @RequestParam(name = "page", required = false) Integer pageNumber,
            @RequestParam(name = "size", required = false) Integer pageSize,
            @RequestParam(name = "sort_attribute", required = false) String sortAttribute,
            @RequestParam(name = "sort_direction", required = false) String sortDirection,
            @RequestParam(name = "min_price", required = false) BigDecimal minPrice,
            @RequestParam(name = "max_price", required = false) BigDecimal maxPrice,
            @RequestParam(name = "minimum_average_rating", required = false) Integer minimumAverageRating,
            @RequestParam(name = "brand_names", required = false) List<String> brandNames,
            @RequestParam(name = "seller_names", required = false) List<String> sellerNames,
            @RequestParam(name = "keyword", required = false) String keyword) {

        if ((pageNumber == null || pageNumber == 0)
                && (pageSize == null || pageSize <= 50)
                && minPrice == null
                && maxPrice == null
                && minimumAverageRating == null
                && brandNames == null
                && sellerNames == null
                && keyword == null) {
            return ResponseEntity.ok(firstPageCache.get(pageSize, sortAttribute, sortDirection));
        }

        return ResponseEntity.ok(productService.getProductDtos(
                pageNumber,
                pageSize,
                sortAttribute,
                sortDirection,
                minPrice,
                maxPrice,
                minimumAverageRating,
                brandNames,
                sellerNames,
                keyword));
    }

    @Override
    @PostMapping("/ids")
    public ResponseEntity<List<ProductInfoDto>> getProductsByIds(
            @Valid @RequestBody final ProductIdsDto productIdsDto) {
        var products = productService.getProductDtosByIds(productIdsDto.getProductIds());
        log.debug("product.ids.fetched: count={}", products.size());
        return ResponseEntity.ok(products);
    }

    @Override
    @GetMapping("/{productId}")
    public ResponseEntity<ProductInfoDto> getProductById(@PathVariable final UUID productId) {
        log.debug("product.get: productId={}", productId);
        return ResponseEntity.ok(productService.getProductDtoById(productId));
    }
}
