package com.rbac.mapper.projection;


/**
 * GROUP BY 计数的结果行：{@code id} 是被分组的父行，{@code total} 是子行数。
 */
public class IdCount {

    private Long id;

    private Long total;

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public Long getTotal() {
        return total;
    }

    public void setTotal(Long total) {
        this.total = total;
    }
}
