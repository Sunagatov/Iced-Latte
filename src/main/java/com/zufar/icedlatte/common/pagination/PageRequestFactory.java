package com.zufar.icedlatte.common.pagination;

import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;

import com.zufar.icedlatte.common.exception.BadRequestException;

import lombok.experimental.UtilityClass;

@UtilityClass
public class PageRequestFactory {

    public static Pageable of(final int page, final int size, final String sortAttribute, final String sortDirection) {
        String normalizedSortAttribute = sortAttribute.trim();
        Sort sort = Sort.by(normalizedSortAttribute);
        sort = Sort.Direction.fromString(sortDirection.trim()) == Sort.Direction.ASC
                ? sort.ascending()
                : sort.descending();
        if (!"id".equals(normalizedSortAttribute)) {
            sort = sort.and(Sort.by(Sort.Direction.ASC, "id"));
        }
        return of(page, size, sort);
    }

    public static PageRequest of(final int page, final int size, final Sort sort) {
        if ((long) page * size > Integer.MAX_VALUE) {
            throw new BadRequestException("Page and size produce an offset outside the supported range.");
        }
        return PageRequest.of(page, size, sort);
    }
}
