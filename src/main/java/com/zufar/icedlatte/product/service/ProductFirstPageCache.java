package com.zufar.icedlatte.product.service;

import java.time.Duration;

import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.zufar.icedlatte.openapi.dto.ProductListWithPaginationInfoDto;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class ProductFirstPageCache {

    private final ProductService productService;
    private final Cache<FirstPage, ProductListWithPaginationInfoDto> pages = Caffeine.newBuilder()
            .maximumSize(32)
            .expireAfterWrite(Duration.ofSeconds(20))
            .build();

    public ProductListWithPaginationInfoDto get(
            @Nullable Integer size, @Nullable String sortAttribute, @Nullable String sortDirection) {
        return pages.get(
                new FirstPage(size, sortAttribute, sortDirection),
                page -> productService.getProductDtos(
                        0,
                        page.size(),
                        page.sortAttribute(),
                        page.sortDirection(),
                        null,
                        null,
                        null,
                        null,
                        null,
                        null));
    }

    private record FirstPage(
            @Nullable Integer size,
            @Nullable String sortAttribute,
            @Nullable String sortDirection) {}
}
