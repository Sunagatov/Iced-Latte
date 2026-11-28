package com.zufar.icedlatte.product.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

import org.junit.jupiter.api.Test;

import com.zufar.icedlatte.openapi.dto.ProductListWithPaginationInfoDto;

class ProductFirstPageCacheTest {

    @Test
    void reusesIdenticalFirstPageWithoutMixingSortOrders() {
        ProductService products = mock(ProductService.class);
        ProductFirstPageCache cache = new ProductFirstPageCache(products);
        var ascending = new ProductListWithPaginationInfoDto();
        var descending = new ProductListWithPaginationInfoDto();
        when(products.getProductDtos(0, 8, "price", "asc", null, null, null, null, null, null))
                .thenReturn(ascending);
        when(products.getProductDtos(0, 8, "price", "desc", null, null, null, null, null, null))
                .thenReturn(descending);

        assertThat(cache.get(8, "price", "asc")).isSameAs(ascending);
        assertThat(cache.get(8, "price", "desc")).isSameAs(descending);
        assertThat(cache.get(8, "price", "asc")).isSameAs(ascending);
        verify(products).getProductDtos(0, 8, "price", "asc", null, null, null, null, null, null);
        verify(products).getProductDtos(0, 8, "price", "desc", null, null, null, null, null, null);
    }
}
