package com.pulsewiki.idp.dto.response;

import com.pulsewiki.document.model.enums.DocType;
import com.pulsewiki.document.model.enums.SecurityLevel;

import java.util.List;

/**
 * Siêu dữ liệu do AI gợi ý (tiêu đề, loại tài liệu, mức bảo mật, nhãn và tóm tắt ngắn)
 * hoặc kết quả suy luận cục bộ khi dịch vụ AI tạm gián đoạn (`aiFallback = true`) — KAN-29.
 */
public record AiSuggestedMetadata(
        String suggestedTitle,
        DocType suggestedDocType,
        SecurityLevel suggestedSecurityLevel,
        List<String> suggestedTags,
        String suggestedSummary,
        boolean aiFallback
) {
}
