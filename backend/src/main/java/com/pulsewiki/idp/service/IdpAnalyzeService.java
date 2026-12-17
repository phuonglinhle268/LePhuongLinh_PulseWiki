package com.pulsewiki.idp.service;

import com.pulsewiki.audit.dto.response.PiiScanResult;
import com.pulsewiki.audit.service.AuditEventService;
import com.pulsewiki.audit.service.PiiScannerService;
import com.pulsewiki.auth.dto.response.OrgSettingsResponse;
import com.pulsewiki.auth.model.enums.Role;
import com.pulsewiki.auth.repository.DepartmentRepository;
import com.pulsewiki.auth.repository.OrganizationRepository;
import com.pulsewiki.auth.security.UserPrincipal;
import com.pulsewiki.auth.service.OrgSettingsService;
import com.pulsewiki.billing.dto.response.OrgQuotaLimits;
import com.pulsewiki.billing.service.OrgQuotaService;
import com.pulsewiki.common.exception.ApiException;
import com.pulsewiki.document.dto.response.StoredFileResult;
import com.pulsewiki.document.model.enums.DocType;
import com.pulsewiki.document.model.enums.SecurityLevel;
import com.pulsewiki.document.service.DocumentAccessService;
import com.pulsewiki.document.service.FileStorageService;
import com.pulsewiki.idp.dto.response.AiSuggestedMetadata;
import com.pulsewiki.idp.dto.response.ExtractedDocumentText;
import com.pulsewiki.idp.dto.response.IdpAnalyzeResponse;
import com.pulsewiki.idp.dto.response.MatchedDocumentInfo;
import com.pulsewiki.idp.repository.IdpMatchRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Dịch vụ phân tích Smart Upload (`POST /api/v1/idp/analyze`) — KAN-30 / UC-09 / UC-10:
 * 1. Kiểm tra RBAC, phòng ban, hạn mức dung lượng gói và lưu tệp bằng UUID key (Magic Bytes <= 10MB).
 * 2. Trích xuất văn bản cục bộ (PDFBox/POI/UTF-8) hoặc điều hướng sang Gemini OCR (cấm tuyệt đối ảnh scan nhạy cảm).
 * 3. Chạy bộ quét Pre-LLM PII cục bộ (`PiiScannerService`) trước khi gọi AI gợi ý Metadata.
 * 4. Phát hiện tài liệu cũ trùng/tương đồng kèm link và 2 lựa chọn `UPDATE_VERSION` / `CREATE_NEW`.
 *
 * <p>Lưu ý: toàn bộ luồng gọi HTTP AI nằm hoàn toàn ngoài Database Transaction (Quy tắc bất biến #5).
 */
@Service
public class IdpAnalyzeService {

    private static final List<String> STANDARD_ACTIONS = List.of("UPDATE_VERSION", "CREATE_NEW");

    private final DocumentAccessService accessService;
    private final DepartmentRepository departmentRepository;
    private final OrganizationRepository organizationRepository;
    private final OrgSettingsService orgSettingsService;
    private final OrgQuotaService orgQuotaService;
    private final FileStorageService fileStorageService;
    private final TextExtractorService textExtractorService;
    private final PiiScannerService piiScannerService;
    private final GeminiClient geminiClient;
    private final IdpMatchRepository idpMatchRepository;
    private final AuditEventService auditEventService;

    public IdpAnalyzeService(
            DocumentAccessService accessService,
            DepartmentRepository departmentRepository,
            OrganizationRepository organizationRepository,
            OrgSettingsService orgSettingsService,
            OrgQuotaService orgQuotaService,
            FileStorageService fileStorageService,
            TextExtractorService textExtractorService,
            PiiScannerService piiScannerService,
            GeminiClient geminiClient,
            IdpMatchRepository idpMatchRepository,
            AuditEventService auditEventService
    ) {
        this.accessService = accessService;
        this.departmentRepository = departmentRepository;
        this.organizationRepository = organizationRepository;
        this.orgSettingsService = orgSettingsService;
        this.orgQuotaService = orgQuotaService;
        this.fileStorageService = fileStorageService;
        this.textExtractorService = textExtractorService;
        this.piiScannerService = piiScannerService;
        this.geminiClient = geminiClient;
        this.idpMatchRepository = idpMatchRepository;
        this.auditEventService = auditEventService;
    }

    /**
     * Phân tích tệp tải lên và trả về kết quả xem trước an toàn (chưa lưu vào bảng {@code documents}).
     */
    public IdpAnalyzeResponse analyze(
            UserPrincipal principal,
            MultipartFile file,
            UUID departmentId,
            boolean sensitiveDeclared
    ) {
        UUID orgId = accessService.requireCompanyOrgId(principal);
        if (principal.role() == Role.VIEWER) {
            throw new ApiException(
                    HttpStatus.FORBIDDEN,
                    "AUTH_FORBIDDEN",
                    "Người xem không có quyền tải lên tài liệu."
            );
        }

        departmentRepository.findByIdAndOrgIdAndDeletedAtIsNull(departmentId, orgId)
                .orElseThrow(() -> new ApiException(
                        HttpStatus.NOT_FOUND,
                        "RESOURCE_NOT_FOUND",
                        "Không tìm thấy phòng ban cố định trong công ty."
                ));
        if (principal.role() != Role.COMPANY_ADMIN && !principal.departmentIds().contains(departmentId)) {
            throw new ApiException(
                    HttpStatus.FORBIDDEN,
                    "AUTH_FORBIDDEN",
                    "Bạn chỉ được tải tài liệu vào phòng ban mình phụ trách."
            );
        }

        // Kiểm tra hạn mức dung lượng lưu trữ của gói cước hiện tại
        OrgQuotaLimits limits = orgQuotaService.getQuotaLimits(orgId);
        int storageUsedMb = organizationRepository.findById(orgId)
                .map(org -> org.getStorageUsedMb())
                .orElse(0);
        int fileMb = file == null ? 0 : (int) Math.max(1L, (file.getSize() + 1024L * 1024L - 1L) / (1024L * 1024L));
        int maxStorageMb = limits.maxStorageGb() * 1024;
        if (storageUsedMb + fileMb > maxStorageMb) {
            throw new ApiException(
                    HttpStatus.TOO_MANY_REQUESTS,
                    "QUOTA_EXCEEDED",
                    "Dung lượng lưu trữ của gói " + limits.planCode() + " đã đạt giới hạn.",
                    Map.of(
                            "quotaType", "STORAGE_MB",
                            "limit", maxStorageMb,
                            "used", storageUsedMb
                    )
            );
        }

        // Bước 1: Kiểm tra Magic Bytes <= 10MB và lưu tạm bằng UUID key
        StoredFileResult stored = fileStorageService.store(orgId, file);

        try {
            byte[] storedBytes = fileStorageService.readBytes(stored.storageKey());

            // Bước 2: Trích xuất văn bản cục bộ hoặc OCR (chặn cứng ảnh scan nhạy cảm)
            ExtractedDocumentText extracted = textExtractorService.extract(stored.fileType(), storedBytes);
            String markdownText;
            if (extracted.requiresOcr()) {
                if (sensitiveDeclared) {
                    throw new ApiException(
                            HttpStatus.UNPROCESSABLE_ENTITY,
                            "PII_BLOCKED",
                            "Ảnh scan hoặc PDF scan được khai báo nhạy cảm không được phép gửi lên Cloud OCR."
                    );
                }
                markdownText = geminiClient.ocrVietnameseDocument(storedBytes, stored.mimeType(), false);
            } else {
                markdownText = extracted.combinedText();
            }

            // Bước 3: Quét PII cục bộ Pre-LLM trước khi gọi bất kỳ API AI sinh nội dung nào
            OrgSettingsResponse orgSettings = orgSettingsService.getSettings(principal);
            PiiScanResult piiScan = piiScannerService.scanAndEnforce(markdownText, orgSettings.piiPolicy());

            // Bước 4: Gợi ý Metadata AI (CHỈ gửi bản đã che mờ PII; nếu tắt AI hoặc nhạy cảm thì suy luận cục bộ)
            AiSuggestedMetadata suggestedMetadata;
            if (!sensitiveDeclared && piiScan.aiAllowed() && piiScan.sanitizedTextForAi() != null) {
                suggestedMetadata = geminiClient.suggestMetadata(piiScan.sanitizedTextForAi());
            } else {
                suggestedMetadata = new AiSuggestedMetadata(
                        stripExtension(stored.originalFilename()),
                        DocType.OTHER,
                        SecurityLevel.RESTRICTED,
                        List.of(),
                        "",
                        true
                );
            }

            // Bước 5: Kiểm tra trùng lặp tuyệt đối / tương đồng tiêu đề trong cùng orgId
            String textSha256 = computeSha256Hex(markdownText);
            MatchedDocumentInfo matchedDoc = idpMatchRepository.findBestMatch(
                    orgId,
                    stored.sha256Hash(),
                    textSha256,
                    suggestedMetadata.suggestedTitle()
            ).orElse(null);

            auditEventService.record(
                    orgId,
                    principal.userId(),
                    "IDP_ANALYZE",
                    "DOCUMENT",
                    matchedDoc != null ? matchedDoc.documentId() : null,
                    Map.of(
                            "fileType", stored.fileType().name(),
                            "requiresOcr", extracted.requiresOcr(),
                            "piiDetected", piiScan.piiDetected(),
                            "matchedExisting", matchedDoc != null
                    )
            );

            return new IdpAnalyzeResponse(
                    stored.storageKey(),
                    stored.originalFilename(),
                    stored.fileType(),
                    stored.mimeType(),
                    stored.sizeBytes(),
                    stored.sha256Hash(),
                    departmentId,
                    extracted.pageCount(),
                    extracted.requiresOcr(),
                    sensitiveDeclared,
                    markdownText,
                    piiScan,
                    suggestedMetadata,
                    matchedDoc,
                    STANDARD_ACTIONS
            );
        } catch (RuntimeException ex) {
            // Dọn tệp tạm nếu quá trình phân tích bị chặn (422 PII_BLOCKED, lỗi OCR...)
            fileStorageService.deleteIfExists(stored.storageKey());
            throw ex;
        }
    }

    private String stripExtension(String filename) {
        if (filename == null || filename.isBlank()) {
            return "Tài liệu mới";
        }
        int dot = filename.lastIndexOf('.');
        return dot > 0 ? filename.substring(0, dot) : filename;
    }

    private String computeSha256Hex(String text) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest((text == null ? "" : text).getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hash);
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("Không khởi tạo được thuật toán SHA-256", ex);
        }
    }
}
