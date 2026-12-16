package com.pulsewiki.common.dto.response;

import java.util.List;

/**
 * Cấu trúc phản hồi phân trang chuẩn cho toàn bộ API danh sách (docs/API_CONTRACT.md mục 3.2).
 *
 * @param items danh sách phần tử của trang hiện tại
 * @param page chỉ số trang (bắt đầu từ 0)
 * @param size số phần tử mỗi trang (mặc định 20, tối đa 100)
 * @param totalElements tổng số bản ghi khớp điều kiện lọc
 * @param totalPages tổng số trang
 * @param <T> kiểu DTO của từng phần tử trong danh sách
 */
public record PagedResponse<T>(
        List<T> items,
        int page,
        int size,
        long totalElements,
        int totalPages
) {
    /** Tính tự động tổng số trang từ totalElements và size. */
    public static <T> PagedResponse<T> of(List<T> items, int page, int size, long totalElements) {
        int totalPages = totalElements == 0 ? 0 : (int) Math.ceil((double) totalElements / size);
        return new PagedResponse<>(items, page, size, totalElements, totalPages);
    }
}
