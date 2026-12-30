package com.pulsewiki.quality.controller;

import com.pulsewiki.auth.security.UserPrincipal;
import com.pulsewiki.quality.dto.response.NotificationItemResponse;
import com.pulsewiki.quality.service.NotificationService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

/**
 * Controller quản lý thông báo cá nhân trong tổ chức (`/api/v1/notifications`, KAN-44).
 */
@RestController
@RequestMapping("/api/v1/notifications")
public class NotificationController {

    private final NotificationService notificationService;

    public NotificationController(NotificationService notificationService) {
        this.notificationService = notificationService;
    }

    @GetMapping
    public ResponseEntity<List<NotificationItemResponse>> listMyNotifications() {
        UserPrincipal principal = UserPrincipal.current();
        return ResponseEntity.ok(notificationService.listMyNotifications(principal));
    }

    @PostMapping("/{id}/read")
    public ResponseEntity<Void> markAsRead(@PathVariable UUID id) {
        UserPrincipal principal = UserPrincipal.current();
        notificationService.markAsRead(principal, id);
        return ResponseEntity.noContent().build();
    }

    /**
     * Đánh dấu tất cả thông báo của người dùng hiện tại là đã đọc (KAN-164).
     */
    @PostMapping("/read-all")
    public ResponseEntity<Void> markAllAsRead() {
        UserPrincipal principal = UserPrincipal.current();
        notificationService.markAllAsRead(principal);
        return ResponseEntity.noContent().build();
    }
}
