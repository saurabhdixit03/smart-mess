package com.smartmess.backend.repository;

import java.time.LocalDate;
import java.util.List;

import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.smartmess.backend.repository.projection.CombinationObservationProjection;
import com.smartmess.backend.repository.projection.DishFeedbackObservationProjection;
import com.smartmess.backend.repository.projection.DishRatingAnalyticsProjection;

import org.springframework.data.jpa.repository.JpaRepository;

import com.smartmess.backend.entity.DishFeedbackRating;
import com.smartmess.backend.entity.MealFeedback;

public interface DishFeedbackRatingRepository
        extends JpaRepository<DishFeedbackRating, Long> {

    /*
     * Returns all dish ratings belonging to a feedback submission.
     */
    List<DishFeedbackRating> findByMealFeedback(
            MealFeedback mealFeedback
    );
    
    // for analystics purpose 
    
    @Query("""
            SELECT
                rating.dish.dishId AS dishId,
                rating.dish.name AS dishName,

                COUNT(rating) AS totalRatings,

                AVG(rating.rating) AS averageRating,

                SUM(
                    CASE
                        WHEN rating.rating = 1 THEN 1
                        ELSE 0
                    END
                ) AS oneStarCount,

                SUM(
                    CASE
                        WHEN rating.rating = 2 THEN 1
                        ELSE 0
                    END
                ) AS twoStarCount,

                SUM(
                    CASE
                        WHEN rating.rating = 3 THEN 1
                        ELSE 0
                    END
                ) AS threeStarCount,

                SUM(
                    CASE
                        WHEN rating.rating = 4 THEN 1
                        ELSE 0
                    END
                ) AS fourStarCount,

                SUM(
                    CASE
                        WHEN rating.rating = 5 THEN 1
                        ELSE 0
                    END
                ) AS fiveStarCount

            FROM DishFeedbackRating rating

            WHERE rating.mealFeedback.mess.messId = :messId

            GROUP BY
                rating.dish.dishId,
                rating.dish.name

            ORDER BY
                AVG(rating.rating) DESC,
                COUNT(rating) DESC
            """)
    List<DishRatingAnalyticsProjection> getDishRatingAnalytics(
            @Param("messId") Long messId
    );   
    
    // Observation Projection Query
    
    @Query("""
            SELECT
            	rating.mealFeedback.mealFeedbackId AS mealFeedbackId,
                rating.mealFeedback.mess.messId AS messId,
                rating.mealFeedback.mealRecord.menu.menuId AS menuId,
                rating.mealFeedback.mealRecord.menu.menuDate AS menuDate,
                rating.mealFeedback.mealRecord.menu.mealSession AS mealSession,
                rating.dish.dishId AS dishId,
                rating.dish.name AS dishName,
                rating.rating AS rating,
                CASE
                    WHEN rating.dish.dishId = rating.mealFeedback.commentedDish.dishId
                    THEN rating.mealFeedback.commonComment
                    ELSE NULL
                END AS comment

            FROM DishFeedbackRating rating

            WHERE rating.mealFeedback.mess.messId = :messId

            ORDER BY
                rating.mealFeedback.mealRecord.menu.menuDate DESC,
                rating.mealFeedback.mealRecord.menu.menuId DESC,
                rating.dish.dishId
            """)
    List<DishFeedbackObservationProjection> getDishFeedbackObservations(
            @Param("messId") Long messId
    );

    /*
     * Combination Observations Query
     *
     * Returns one row per dish rating together with the menu
     * composition and customer context needed to identify menu
     * combinations.
     *
     * The Sabji slot IDs are read from the Menu entity, because an
     * empty Sabji slot is a property of the published menu and
     * cannot be derived from the rated dishes.
     *
     * The date range restricts the observations to a single analysis
     * window. A null start or end date leaves the window unbounded.
     *
     * Results are restricted to the authenticated mess.
     */
    @Query("""
            SELECT
                rating.mealFeedback.mealFeedbackId AS mealFeedbackId,
                rating.mealFeedback.mealRecord.menu.menuId AS menuId,
                rating.mealFeedback.mealRecord.menu.menuDate AS menuDate,
                rating.mealFeedback.mealRecord.menu.mealSession AS mealSession,
                rating.mealFeedback.mealRecord.customer.customerId AS customerId,
                rating.mealFeedback.mealRecord.mealOption AS mealOption,
                rating.dish.dishId AS dishId,
                rating.dish.name AS dishName,
                rating.rating AS rating,
                menu.sabjiOne.dishId AS sabjiOneDishId,
                menu.sabjiOne.name AS sabjiOneDishName,
                menu.sabjiTwo.dishId AS sabjiTwoDishId,
                menu.sabjiTwo.name AS sabjiTwoDishName,
                menu.dal.dishId AS dalDishId,
                menu.dal.name AS dalDishName,
                menu.rice.dishId AS riceDishId,
                menu.rice.name AS riceDishName,
                menu.sweet.dishId AS sweetDishId,
                menu.sweet.name AS sweetDishName

            FROM DishFeedbackRating rating

            JOIN rating.mealFeedback.mealRecord mealRecord
            JOIN mealRecord.menu menu

            WHERE rating.mealFeedback.mess.messId = :messId
              AND (:startDate IS NULL OR menu.menuDate >= :startDate)
              AND (:endDate IS NULL OR menu.menuDate <= :endDate)

            ORDER BY
                menu.menuDate DESC,
                menu.menuId DESC,
                rating.dish.dishId
            """)
    List<CombinationObservationProjection> getCombinationObservations(
            @Param("messId") Long messId,
            @Param("startDate") LocalDate startDate,
            @Param("endDate") LocalDate endDate
    );

}