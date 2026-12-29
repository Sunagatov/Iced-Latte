package com.zufar.icedlatte.review.repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import com.zufar.icedlatte.review.dto.ProductRatingCount;
import com.zufar.icedlatte.review.entity.ProductReview;

@Repository
public interface ProductReviewRepository extends JpaRepository<ProductReview, UUID> {

    @Query(value = "SELECT id FROM product_reviews WHERE id = :reviewId FOR NO KEY UPDATE", nativeQuery = true)
    Optional<UUID> lockVotes(@Param("reviewId") UUID reviewId);

    List<ProductReview> findAllByUserId(UUID userId);

    Optional<ProductReview> findByUserIdAndProductId(UUID userId, UUID productId);

    Page<ProductReview> findAllByUserId(UUID userId, Pageable pageable);

    Page<ProductReview> findPageByProductId(UUID productId, Pageable pageable);

    Page<ProductReview> findPageByProductIdAndProductRatingIn(
            UUID productId, List<Integer> productRatings, Pageable pageable);

    @Query(
            "SELECT new com.zufar.icedlatte.review.dto.ProductRatingCount(productReview.productRating, COUNT(productReview.productRating)) "
                    + "FROM ProductReview productReview "
                    + "WHERE productReview.productId = :productId "
                    + "GROUP BY productReview.productRating")
    List<ProductRatingCount> getRatingsMapByProductId(UUID productId);

    List<ProductReview> findAllByProductId(UUID productId, Pageable pageable);

    boolean existsByIdAndProductId(UUID id, UUID productId);

    String REFRESH_VOTE_COUNTS = """
            UPDATE product_reviews review
            SET (likes_count, dislikes_count) = (
                SELECT count(*) FILTER (WHERE vote.is_like),
                       count(*) FILTER (WHERE NOT vote.is_like)
                FROM product_reviews_likes vote
                WHERE vote.review_id = review.id
            )
            """;

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(nativeQuery = true, value = REFRESH_VOTE_COUNTS + "WHERE review.id = :productReviewId")
    void updateVoteCounts(@Param("productReviewId") UUID productReviewId);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(nativeQuery = true, value = REFRESH_VOTE_COUNTS)
    void updateAllVoteCounts();
}
