package com.mayday.frameset.admin;

import java.util.List;

public record AdminPage<T>(List<T> items, int page, int pageSize, long total) {
    public static int clamp(int page, int pageSize, long total) {
        long lastPage = total == 0 ? 1 : (total - 1) / pageSize + 1;
        return (int) Math.min(page, lastPage);
    }

    public static long offset(int page, int pageSize) {
        return (page - 1L) * pageSize;
    }
}
