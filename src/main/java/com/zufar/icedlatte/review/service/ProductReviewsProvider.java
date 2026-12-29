package com.zufar.icedlatte.review.service;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.jspecify.annotations.Nullable;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import com.zufar.icedlatte.common.config.PaginationConfig;
import com.zufar.icedlatte.common.pagination.PageRequestFactory;
import com.zufar.icedlatte.openapi.dto.ProductReviewDto;
import com.zufar.icedlatte.openapi.dto.ProductReviewRatingStats;
import com.zufar.icedlatte.openapi.dto.ProductReviewsAndRatingsWithPagination;
import com.zufar.icedlatte.review.converter.ProductReviewDtoConverter;
import com.zufar.icedlatte.review.dto.ProductRatingCount;
import com.zufar.icedlatte.review.entity.ProductReview;
import com.zufar.icedlatte.review.exception.ReviewNotFoundException;
import com.zufar.icedlatte.review.repository.ProductReviewRepository;
import com.zufar.icedlatte.review.service.validator.GetReviewsRequestValidator;
import com.zufar.icedlatte.review.service.validator.ProductReviewValidator;
import com.zufar.icedlatte.user.api.UserLookupApi;
import com.zufar.icedlatte.user.api.dto.UserLookupSnapshot;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class ProductReviewsProvider {

    private final ProductReviewRepository reviewRepository;
    private final ProductReviewDtoConverter productReviewDtoConverter;
    private final ProductReviewValidator productReviewValidator;
    private final PaginationConfig paginationConfig;
    private final UserLookupApi userLookupApi;

    @Transactional(propagation = Propagation.REQUIRED, isolation = Isolation.READ_COMMITTED, readOnly = true)
    public ProductReviewsAndRatingsWithPagination getProductReviews(
            final UUID productId,
            final @Nullable Integer pageNumber,
            final @Nullable Integer pageSize,
            final @Nullable String sortAttribute,
            final @Nullable String sortDirection,
            final @Nullable List<Integer> productRatings) {
        productReviewValidator.validateProductExists(productId);
        var pageRequest =
                buildValidatedReviewsPageRequest(pageNumber, pageSize, sortAttribute, sortDirection, productRatings);

        var reviews = productRatings == null
                ? reviewRepository.findPageByProductId(productId, pageRequest)
                : reviewRepository.findPageByProductIdAndProductRatingIn(productId, productRatings, pageRequest);
        return productReviewDtoConverter.toProductReviewsAndRatingsWithPagination(toProductReviewDto(reviews));
    }

    @Transactional(propagation = Propagation.REQUIRED, isolation = Isolation.READ_COMMITTED, readOnly = true)
    public ProductReviewDto getProductReviewForUser(final UUID productId, final UUID userId) {
        productReviewValidator.validateProductExists(productId);
        return reviewRepository
                .findByUserIdAndProductId(userId, productId)
                .map(this::toProductReviewDto)
                .orElseThrow(() -> new ReviewNotFoundException(productId, userId));
    }

    @Transactional(propagation = Propagation.REQUIRED, isolation = Isolation.READ_COMMITTED, readOnly = true)
    public ProductReviewsAndRatingsWithPagination getUserReviews(
            final UUID userId,
            final @Nullable Integer pageNumber,
            final @Nullable Integer pageSize,
            final @Nullable String sortAttribute,
            final @Nullable String sortDirection) {
        var responsePage = toProductReviewDto(reviewRepository.findAllByUserId(
                userId, buildValidatedReviewsPageRequest(pageNumber, pageSize, sortAttribute, sortDirection, null)));
        return productReviewDtoConverter.toProductReviewsAndRatingsWithPagination(responsePage);
    }

    private Page<ProductReviewDto> toProductReviewDto(Page<ProductReview> page) {
        Set<UUID> userIds =
                page.getContent().stream().map(ProductReview::getUserId).collect(Collectors.toSet());
        if (userIds.isEmpty()) {
            return new PageImpl<>(List.of(), page.getPageable(), page.getTotalElements());
        }
        Map<UUID, UserLookupSnapshot> usersById = userLookupApi.getUsersByIds(userIds).stream()
                .collect(Collectors.toMap(UserLookupSnapshot::id, Function.identity()));
        return page.map(productReview -> productReviewDtoConverter.toProductReviewDto(
                productReview,
                java.util.Optional.ofNullable(usersById.get(productReview.getUserId()))
                        .orElseGet(() -> userLookupApi.getUserById(productReview.getUserId()))));
    }

    private ProductReviewDto toProductReviewDto(ProductReview productReview) {
        return productReviewDtoConverter.toProductReviewDto(
                productReview, userLookupApi.getUserById(productReview.getUserId()));
    }

    private Pageable buildValidatedReviewsPageRequest(
            @Nullable Integer pageNumber,
            @Nullable Integer pageSize,
            @Nullable String sortAttribute,
            @Nullable String sortDirection,
            @Nullable List<Integer> productRatings) {
        int page = pageNumber != null ? pageNumber : paginationConfig.defaultPageNumber();
        PaginationConfig.Reviews reviews = paginationConfig.reviews();
        int size = pageSize != null ? pageSize : reviews.defaultPageSize();
        String sortAttr = sortAttribute != null ? sortAttribute : reviews.defaultSortAttribute();
        String sortDir = sortDirection != null ? sortDirection : reviews.defaultSortDirection();
        GetReviewsRequestValidator.validate(page, size, sortAttr, sortDir, productRatings);
        return PageRequestFactory.of(page, size, sortAttr, sortDir);
    }

    @Transactional(propagation = Propagation.REQUIRED, isolation = Isolation.READ_COMMITTED, readOnly = true)
    public ProductReviewRatingStats getStatistics(final UUID productId) {
        productReviewValidator.validateProductExists(productId);

        // READ COMMITTED can see a different set of reviews on each statement.
        List<ProductRatingCount> ratings = reviewRepository.getRatingsMapByProductId(productId);
        long count = 0;
        long totalStars = 0;
        for (ProductRatingCount rating : ratings) {
            count += rating.count();
            totalStars += rating.productRating() * rating.count();
        }
        double average = count == 0 ? 0.0 : Math.round((double) totalStars / count * 10.0) / 10.0;
        return new ProductReviewRatingStats(
                productId,
                average,
                Math.toIntExact(count),
                productReviewDtoConverter.convertToProductRatingMap(ratings));
    }
}
