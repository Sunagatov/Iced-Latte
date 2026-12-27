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

    @Query("SELECT review FROM ProductReview review " + "WHERE review.productId = :productId AND "
            + "(:productRatings IS NULL OR review.productRating IN :productRatings) ")
    Page<ProductReview> findAllProductReviews(
            @Param("productId") UUID productId,
            @Param("productRatings") List<Integer> productRatings,
            Pageable pageable);

    @Query("SELECT COUNT(pr) " + "FROM ProductReview pr " + "WHERE pr.productId = :productId")
    Integer getReviewCountProductById(UUID productId);

    @Query("SELECT AVG(pr.productRating) " + "FROM ProductReview pr " + "WHERE pr.productId = :productId")
    Double getAvgRatingByProductId(UUID productId);

    @Query(
            "SELECT new com.zufar.icedlatte.review.dto.ProductRatingCount(productReview.productRating, COUNT(productReview.productRating)) "
                    + "FROM ProductReview productReview "
                    + "WHERE productReview.productId = :productId "
                    + "GROUP BY productReview.productRating")
    List<ProductRatingCount> getRatingsMapByProductId(UUID productId);

    List<ProductReview> findAllByProductId(UUID productId, Pageable pageable);

    boolean existsByIdAndProductId(UUID id, UUID productId);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(
            nativeQuery = true,
            value = "UPDATE product_reviews " + "SET likes_count = ("
                    + "SELECT count(product_reviews_likes.id) "
                    + "FROM product_reviews_likes "
                    + "WHERE product_reviews_likes.is_like = true AND product_reviews_likes.review_id = :productReviewId"
                    + ") "
                    + "WHERE product_reviews.id = :productReviewId")
    void updateLikesCount(final UUID productReviewId);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(
            nativeQuery = true,
            value = "UPDATE product_reviews " + "SET dislikes_count = ("
                    + "SELECT count(product_reviews_likes.id) "
                    + "FROM product_reviews_likes "
                    + "WHERE product_reviews_likes.is_like = false AND product_reviews_likes.review_id = :productReviewId"
                    + ") "
                    + "WHERE product_reviews.id = :productReviewId")
    void updateDislikesCount(final UUID productReviewId);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(
            nativeQuery = true,
            value = "UPDATE product_reviews pr " + "SET likes_count = ("
                    + "SELECT count(prl.id) "
                    + "FROM product_reviews_likes prl "
                    + "WHERE prl.is_like = true AND prl.review_id = pr.id"
                    + ") "
                    + "WHERE pr.id IN (:productReviewIds)")
    void updateLikesCounts(@Param("productReviewIds") List<UUID> productReviewIds);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(
            nativeQuery = true,
            value = "UPDATE product_reviews pr " + "SET dislikes_count = ("
                    + "SELECT count(prl.id) "
                    + "FROM product_reviews_likes prl "
                    + "WHERE prl.is_like = false AND prl.review_id = pr.id"
                    + ") "
                    + "WHERE pr.id IN (:productReviewIds)")
    void updateDislikesCounts(@Param("productReviewIds") List<UUID> productReviewIds);

    @SuppressWarnings("SqlWithoutWhere")
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(
            nativeQuery = true,
            value = "UPDATE product_reviews pr " + "SET likes_count = ("
                    + "SELECT count(prl.id) "
                    + "FROM product_reviews_likes prl "
                    + "WHERE prl.is_like = true AND prl.review_id = pr.id"
                    + ") "
                    + "WHERE pr.id IS NOT NULL")
    void updateAllLikesCounts();

    @SuppressWarnings("SqlWithoutWhere")
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(
            nativeQuery = true,
            value = "UPDATE product_reviews pr " + "SET dislikes_count = ("
                    + "SELECT count(prl.id) "
                    + "FROM product_reviews_likes prl "
                    + "WHERE prl.is_like = false AND prl.review_id = pr.id"
                    + ") "
                    + "WHERE pr.id IS NOT NULL")
    void updateAllDislikesCounts();
}
