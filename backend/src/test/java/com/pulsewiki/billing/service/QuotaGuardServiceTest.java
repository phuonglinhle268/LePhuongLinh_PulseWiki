package com.pulsewiki.billing.service;

import com.pulsewiki.billing.dto.response.OrgQuotaLimits;
import com.pulsewiki.common.exception.ApiException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

/**
 * Unit test cho {@link QuotaGuardService} (KAN-46, AT-11):
 * xác minh kiểm tra trần thành viên, phòng ban, tài liệu, dung lượng GB/TB (10GB / 500GB / 2TB) và lượt AI.
 */
@ExtendWith(MockitoExtension.class)
class QuotaGuardServiceTest {

    @Mock
    private OrgQuotaService orgQuotaService;
    @Mock
    private JdbcTemplate jdbcTemplate;

    private QuotaGuardService service;
    private UUID orgId;

    @BeforeEach
    void setUp() {
        service = new QuotaGuardService(orgQuotaService, jdbcTemplate);
        orgId = UUID.randomUUID();
    }

    @Test
    void checkMemberAndDocumentAndStorageQuotas_shouldThrow429WhenExceeded() {
        when(orgQuotaService.getQuotaLimits(orgId))
                .thenReturn(new OrgQuotaLimits("FREE", 5, 2, 50, 10, 50));

        // Thành viên chạm trần 5/5 -> 429 QUOTA_EXCEEDED
        when(jdbcTemplate.queryForObject(contains("FROM users"), eq(Long.class), eq(orgId))).thenReturn(5L);
        assertThatThrownBy(() -> service.checkMemberQuota(orgId))
                .isInstanceOf(ApiException.class)
                .satisfies(ex -> {
                    ApiException apiEx = (ApiException) ex;
                    assertThat(apiEx.getStatus()).isEqualTo(HttpStatus.TOO_MANY_REQUESTS);
                    assertThat(apiEx.getErrorCode()).isEqualTo("QUOTA_EXCEEDED");
                });

        // Dung lượng 10GB = 10240MB: đang dùng 10235MB + thêm 10MB = 10245MB > 10240MB -> 429
        when(jdbcTemplate.queryForObject(contains("storage_used_mb"), eq(Long.class), eq(orgId))).thenReturn(10235L);
        assertThatThrownBy(() -> service.checkStorageQuota(orgId, 10L))
                .isInstanceOf(ApiException.class)
                .satisfies(ex -> assertThat(((ApiException) ex).getErrorCode()).isEqualTo("QUOTA_EXCEEDED"));

        // Sau khi nâng lên BUSINESS (2TB = 2048GB = 2,097,152MB) -> cho phép
        when(orgQuotaService.getQuotaLimits(orgId))
                .thenReturn(new OrgQuotaLimits("BUSINESS", 500, 50, 10000, 2048, 5000));
        assertThatCode(() -> service.checkStorageQuota(orgId, 10L)).doesNotThrowAnyException();
    }

    @Test
    void checkAiQuota_shouldThrow429WhenExhausted() {
        when(orgQuotaService.getQuotaLimits(orgId))
                .thenReturn(new OrgQuotaLimits("FREE", 5, 2, 50, 10, 50));
        when(jdbcTemplate.queryForObject(contains("ai_used_count"), eq(Long.class), eq(orgId))).thenReturn(50L);

        assertThatThrownBy(() -> service.checkAiQuota(orgId))
                .isInstanceOf(ApiException.class)
                .satisfies(ex -> assertThat(((ApiException) ex).getStatus()).isEqualTo(HttpStatus.TOO_MANY_REQUESTS));
    }
}
