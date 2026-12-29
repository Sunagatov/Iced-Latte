package com.zufar.icedlatte.review.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import com.zufar.icedlatte.common.config.PaginationConfig;
import com.zufar.icedlatte.openapi.dto.ProductReviewRatingStats;
import com.zufar.icedlatte.openapi.dto.RatingMap;
import com.zufar.icedlatte.review.converter.ProductReviewDtoConverter;
import com.zufar.icedlatte.review.dto.ProductRatingCount;
import com.zufar.icedlatte.review.repository.ProductReviewRepository;
import com.zufar.icedlatte.review.service.validator.ProductReviewValidator;

@ExtendWith(MockitoExtension.class)
@DisplayName("ProductReviewsProvider statistics tests")
class ProductReviewsStatisticsTest {

    @InjectMocks
    ProductReviewsProvider productReviewsProvider;

    @Mock
    ProductReviewRepository reviewRepository;

    @Mock
    ProductReviewDtoConverter productReviewDtoConverter;

    @Mock
    ProductReviewValidator productReviewValidator;

    @Mock
    PaginationConfig paginationConfig;

    @Test
    void derivesRoundedAverageCountAndHistogramFromTheSameGroups() {
        UUID productId = UUID.randomUUID();
        var ratings = List.of(new ProductRatingCount(1, 1), new ProductRatingCount(5, 2));
        RatingMap expected = new RatingMap(2, 0, 0, 0, 1);
        when(reviewRepository.getRatingsMapByProductId(productId)).thenReturn(ratings);
        when(productReviewDtoConverter.convertToProductRatingMap(ratings)).thenReturn(expected);

        ProductReviewRatingStats result = productReviewsProvider.getStatistics(productId);

        assertEquals(productId, result.getProductId());
        assertEquals(3.7, result.getAvgRating());
        assertEquals(3, result.getReviewsCount());
        assertEquals(expected, result.getRatingMap());
        verify(productReviewValidator).validateProductExists(productId);
        verify(reviewRepository).getRatingsMapByProductId(productId);
        verifyNoMoreInteractions(reviewRepository);
    }

    @Test
    void returnsZeroAverageAndEmptyHistogramForNoReviews() {
        UUID productId = UUID.randomUUID();
        when(reviewRepository.getRatingsMapByProductId(productId)).thenReturn(List.of());
        when(productReviewDtoConverter.convertToProductRatingMap(List.of())).thenReturn(new RatingMap());

        var result = productReviewsProvider.getStatistics(productId);

        assertEquals(0.0, result.getAvgRating());
        assertEquals(0, result.getReviewsCount());
        assertEquals(new RatingMap(), result.getRatingMap());
        verify(productReviewValidator).validateProductExists(productId);
    }
}
