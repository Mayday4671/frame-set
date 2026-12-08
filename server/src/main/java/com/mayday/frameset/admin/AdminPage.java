package com.mayday.frameset.admin;

import java.util.List;

/**
 * 通用页码分页响应模型（后台列表与参考图库共用）。
 */
public record AdminPage<T>(List<T> items, int page, int pageSize, long total) {
    /**
     * 将请求页码钳制在有效范围内（无数据时返回第 1 页，越界时回退到最后一页）。
     */
    public static int clamp(int page, int pageSize, long total) {
        long lastPage = total == 0 ? 1 : (total - 1) / pageSize + 1;
        return (int) Math.min(page, lastPage);
    }

    /**
     * 根据 1 起始页码计算 SQL OFFSET 偏移量。
     */
    public static long offset(int page, int pageSize) {
        return (page - 1L) * pageSize;
    }
}
