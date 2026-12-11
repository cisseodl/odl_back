package com.odc.aws_learning.app.controller;

import com.odc.aws_learning.app.dto.AuditLogDto;
import com.odc.aws_learning.app.dto.AuditLogSiemDto;
import com.odc.aws_learning.app.service.AdminAnalyticsService;
import com.odc.aws_learning.app.service.AuditService;
import com.odc.aws_learning.app.wrapper.UserActivitySummaryDTO;
import com.odc.aws_learning.auth.base.response.CResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

@RestController
@RequestMapping("/api/admin/reports")
@RequiredArgsConstructor
@PreAuthorize("hasRole('ADMIN')")
public class AdminReportsController {

    private static final int MAX_PAGE_SIZE = 100;
    private static final Set<String> ALLOWED_SORT_FIELDS = Set.of(
            "id", "actorId", "action", "resource", "userName", "dateAction", "createdAt", "status"
    );

    private final AdminAnalyticsService adminAnalyticsService;
    private final AuditService auditService;

    @GetMapping("/user-activity")
    public CResponse<Page<UserActivitySummaryDTO>> getUserActivitySummary(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        int safePage = Math.max(0, page);
        int safeSize = Math.max(1, Math.min(size, MAX_PAGE_SIZE));
        Page<UserActivitySummaryDTO> userActivity = adminAnalyticsService.getUserActivitySummary(safePage, safeSize);
        return CResponse.success(userActivity, "User activity summary fetched successfully.");
    }

    @GetMapping("/audit/logs")
    public CResponse<Page<AuditLogDto>> getAllAuditLogs(
            @PageableDefault(page = 0, size = 20, sort = "createdAt", direction = Sort.Direction.DESC) Pageable pageable,
            @RequestParam(required = false) Long userId,
            @RequestParam(required = false) Long actorId,
            @RequestParam(required = false) String action,
            @RequestParam(required = false) String resource,
            @RequestParam(required = false) String search,
            @RequestParam(required = false) String startDate, // YYYY-MM-DD
            @RequestParam(required = false) String endDate) { // YYYY-MM-DD
        Pageable safePageable = sanitizePageable(pageable);
        Long targetActorId = actorId != null ? actorId : userId;
        Page<AuditLogDto> auditLogs = adminAnalyticsService.getAuditLogs(safePageable, targetActorId, action, resource, search, startDate, endDate);
        return CResponse.success(auditLogs, "Audit logs fetched successfully.");
    }

    @GetMapping("/audit/logs/{userId}")
    public CResponse<Page<AuditLogDto>> getUserAuditLogs(
            @PathVariable Long userId,
            @PageableDefault(page = 0, size = 20, sort = "createdAt", direction = Sort.Direction.DESC) Pageable pageable,
            @RequestParam(required = false) String action,
            @RequestParam(required = false) String resource,
            @RequestParam(required = false) String search,
            @RequestParam(required = false) String startDate, // YYYY-MM-DD
            @RequestParam(required = false) String endDate) { // YYYY-MM-DD
        Pageable safePageable = sanitizePageable(pageable);
        Page<AuditLogDto> auditLogs = adminAnalyticsService.getAuditLogs(safePageable, userId, action, resource, search, startDate, endDate);
        return CResponse.success(auditLogs, "User audit logs fetched successfully.");
    }

    /**
     * Endpoint strictement conforme au format de la checklist SOC / SIEM QRadar :
     * retourne exclusivement les 5 champs : id, actor_id, action, date_action, created_at.
     */
    @GetMapping("/audit/siem")
    public CResponse<Page<AuditLogSiemDto>> getAuditLogsSiemFormat(
            @PageableDefault(page = 0, size = 50, sort = "id", direction = Sort.Direction.ASC) Pageable pageable,
            @RequestParam(required = false) Long actorId,
            @RequestParam(required = false) String action,
            @RequestParam(required = false) String startDate,
            @RequestParam(required = false) String endDate) {
        Pageable safePageable = sanitizePageable(pageable);
        Page<AuditLogSiemDto> siemLogs = adminAnalyticsService.getAuditLogsSiem(safePageable, actorId, action, startDate, endDate);
        return CResponse.success(siemLogs, "SIEM audit logs fetched successfully.");
    }

    @GetMapping("/audit/recent")
    public CResponse<List<AuditLogDto>> getRecentActivity(@RequestParam(defaultValue = "10") int limit) {
        return auditService.getRecentActivity(limit);
    }

    private Pageable sanitizePageable(Pageable pageable) {
        int safePage = Math.max(0, pageable.getPageNumber());
        int safeSize = Math.max(1, Math.min(pageable.getPageSize(), MAX_PAGE_SIZE));

        List<Sort.Order> safeOrders = pageable.getSort().stream()
                .map(order -> {
                    String property = mapSortAlias(order.getProperty());
                    if (!ALLOWED_SORT_FIELDS.contains(property)) {
                        throw new IllegalArgumentException("Champ de tri non autorisé: " + order.getProperty());
                    }
                    return new Sort.Order(order.getDirection(), property);
                })
                .collect(Collectors.toList());

        Sort safeSort = safeOrders.isEmpty()
                ? Sort.by(Sort.Direction.DESC, "createdAt")
                : Sort.by(safeOrders);

        return PageRequest.of(safePage, safeSize, safeSort);
    }

    private String mapSortAlias(String property) {
        if ("actor_id".equals(property)) return "actorId";
        if ("date_action".equals(property)) return "dateAction";
        if ("created_at".equals(property)) return "createdAt";
        return property;
    }
}
