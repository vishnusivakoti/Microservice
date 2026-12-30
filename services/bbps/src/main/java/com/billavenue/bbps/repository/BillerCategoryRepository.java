package com.billavenue.bbps.repository;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

import com.billavenue.bbps.entity.BillerCategory;

/**
 * Bill-category reference list (Flyway V7). Ordered reads preserve the
 * frontend display order ({@code sort_order}).
 */
public interface BillerCategoryRepository extends JpaRepository<BillerCategory, Long> {

    /**
     * Case-insensitive exact lookup — used by add-biller resolution to find
     * the canonical spelling of an MDM category value.
     *
     * @param categoryName category name as returned by MDM (any case)
     * @return the stored row, if the category is known
     */
    Optional<BillerCategory> findByCategoryNameIgnoreCase(String categoryName);

    /**
     * All categories in frontend display order.
     *
     * @return rows ordered by {@code sort_order}
     */
    List<BillerCategory> findAllByOrderBySortOrderAsc();
}
