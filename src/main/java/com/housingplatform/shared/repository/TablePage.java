package com.housingplatform.shared.repository;

import java.util.Map;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;

/**
 * A page that also says what the list can be filtered and sorted by ({@code tableFields}), for the
 * website's table. Made by {@link TableQuery#describe}.
 */
public class TablePage<T> extends PageImpl<T> {

    private final transient Map<String, Object> tableFields;

    TablePage(Page<T> page, Map<String, Object> tableFields) {
        super(page.getContent(), page.getPageable(), page.getTotalElements());
        this.tableFields = tableFields;
    }

    public Map<String, Object> getTableFields() {
        return tableFields;
    }
}
