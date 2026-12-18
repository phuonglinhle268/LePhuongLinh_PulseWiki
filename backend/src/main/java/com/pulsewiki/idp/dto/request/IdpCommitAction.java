package com.pulsewiki.idp.dto.request;

/**
 * Hai lựa chọn khi xác nhận lưu tài liệu từ luồng Smart Upload IDP (KAN-31):
 * - {@code CREATE_NEW}: Tạo tài liệu mới hoàn toàn (v1.0).
 * - {@code UPDATE_VERSION}: Cập nhật thêm phiên bản mới cho tài liệu đã tồn tại.
 */
public enum IdpCommitAction {
    CREATE_NEW,
    UPDATE_VERSION
}
