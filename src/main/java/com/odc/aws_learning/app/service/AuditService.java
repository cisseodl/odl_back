package com.odc.aws_learning.app.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.odc.aws_learning.app.dto.AuditLogDto;
import com.odc.aws_learning.app.entity.ActivityLog;
import com.odc.aws_learning.app.repository.ActivityLogRepository;
import com.odc.aws_learning.auth.base.response.CResponse;
import com.odc.aws_learning.auth.entities.User;
import com.odc.aws_learning.auth.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.request.RequestAttributes;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import javax.servlet.http.HttpServletRequest;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class AuditService {

    private static final Logger log = LoggerFactory.getLogger(AuditService.class);
    /**
     * Logger dédié SIEM / QRadar (configuré dans logback-spring.xml).
     * Émet une ligne structurée LEEF/clé=valeur par événement d'audit.
     */
    private static final Logger SIEM_AUDIT_LOGGER = LoggerFactory.getLogger("AUDIT_LOG");
    private static final DateTimeFormatter DATE_FORMATTER = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    private static final int MAX_RECENT_LIMIT = 100;

    private final ActivityLogRepository activityLogRepository;
    private final UserRepository userRepository;
    private final ObjectMapper objectMapper;

    /**
     * Enregistre une action pour l'utilisateur actuellement authentifié (REQUIRES_NEW : non bloquant pour la transaction métier).
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void logCurrentUserAction(String action, String resource, Map<String, Object> detailsMap) {
        logCurrentUserAction(action, resource, detailsMap, "SUCCESS");
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void logCurrentUserAction(String action, String resource, Map<String, Object> detailsMap, String status) {
        User currentActor = resolveCurrentAuthenticatedUser().orElse(null);
        persistAuditLog(currentActor, currentActor != null ? currentActor.getId() : null, action, resource, serializeDetails(detailsMap), status);
    }

    /**
     * Enregistre une action en précisant explicitement l'acteur (ex. connexion, inscription, changement de mot de passe).
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void logActorAction(User actor, String action, String resource, Map<String, Object> detailsMap, String status) {
        User resolved = actor;
        if (resolved == null) {
            resolved = resolveCurrentAuthenticatedUser().orElse(null);
        } else if (resolved.getId() != null) {
            // Recharger une référence attachée dans la transaction REQUIRES_NEW si disponible
            resolved = userRepository.findById(resolved.getId()).orElse(resolved);
        }
        persistAuditLog(resolved, resolved != null ? resolved.getId() : null, action, resource, serializeDetails(detailsMap), status);
    }

    /**
     * Enregistre un événement sans utilisateur identifié (ex. échec de connexion sur email inconnu).
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void logAnonymousAction(String action, String resource, Map<String, Object> detailsMap, String status) {
        persistAuditLog(null, null, action, resource, serializeDetails(detailsMap), status);
    }

    /**
     * Méthode conservée pour compatibilité ascendante.
     * Privilégie l'acteur authentifié dans SecurityContextHolder s'il est présent, sinon fallback sur userId.
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void logActivity(Long fallbackUserId, String action, String resource, String details) {
        Optional<User> currentActor = resolveCurrentAuthenticatedUser();
        User actor = currentActor.orElseGet(() -> fallbackUserId != null
                ? userRepository.findById(fallbackUserId).orElse(null)
                : null);
        Long actorId = actor != null ? actor.getId() : fallbackUserId;
        persistAuditLog(actor, actorId, action, resource, details, "SUCCESS");
    }

    /**
     * Enregistre une action en passant une Map de détails sérialisée proprement en JSON.
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void logActivity(Long fallbackUserId, String action, String resource, Map<String, Object> detailsMap) {
        logActivity(fallbackUserId, action, resource, serializeDetails(detailsMap));
    }

    private void persistAuditLog(User actor, Long actorId, String action, String resource, String details, String status) {
        try {
            LocalDateTime now = LocalDateTime.now();
            String ipAddress = resolveClientIp();
            String resolvedStatus = (status != null && !status.isBlank()) ? status : "SUCCESS";
            String userName = actor != null
                    ? (actor.getFullName() != null && !actor.getFullName().isBlank() ? actor.getFullName() : actor.getEmail())
                    : "anonymous";

            ActivityLog activityLog = new ActivityLog(
                    actor,
                    actorId,
                    userName,
                    action,
                    resource,
                    details,
                    now,
                    ipAddress,
                    resolvedStatus
            );
            activityLog.setCreatedAt(now);

            ActivityLog saved = activityLogRepository.save(activityLog);
            emitSiemLog(saved);
        } catch (Exception e) {
            log.error("Erreur non bloquante lors de l'enregistrement de l'audit log (action={}, resource={}): {}",
                    action, resource, e.getMessage());
        }
    }

    private void emitSiemLog(ActivityLog saved) {
        String dateActionStr = saved.getDateAction() != null ? saved.getDateAction().format(DATE_FORMATTER) : "";
        String createdAtStr = saved.getCreatedAt() != null ? saved.getCreatedAt().format(DATE_FORMATTER) : dateActionStr;
        String safeAction = sanitizeLogValue(saved.getAction());
        String safeResource = sanitizeLogValue(saved.getResource());
        String safeStatus = sanitizeLogValue(saved.getStatus());
        String safeIp = sanitizeLogValue(saved.getIpAddress());
        String actorIdVal = saved.getActorId() != null ? String.valueOf(saved.getActorId()) : "null";

        // Format LEEF 1.0 compatible IBM QRadar tout en exposant exactement id, actor_id, action, date_action, created_at
        SIEM_AUDIT_LOGGER.info(
                "LEEF:1.0|ODC|ODL-Backend|1.0|{}|\tid={}\tactor_id={}\taction={}\tdate_action={}\tcreated_at={}\tresource={}\tstatus={}\tsrc={}",
                safeAction,
                saved.getId(),
                actorIdVal,
                safeAction,
                dateActionStr,
                createdAtStr,
                safeResource,
                safeStatus,
                safeIp
        );
    }

    private String sanitizeLogValue(String value) {
        if (value == null) {
            return "";
        }
        return value.replace('\t', ' ').replace('\r', ' ').replace('\n', ' ').trim();
    }

    private String serializeDetails(Map<String, Object> detailsMap) {
        if (detailsMap == null || detailsMap.isEmpty()) {
            return null;
        }
        try {
            return objectMapper.writeValueAsString(detailsMap);
        } catch (JsonProcessingException e) {
            log.warn("Impossible de sérialiser detailsMap en JSON: {}", e.getMessage());
            return null;
        }
    }

    private Optional<User> resolveCurrentAuthenticatedUser() {
        try {
            Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
            if (authentication == null || !authentication.isAuthenticated()) {
                return Optional.empty();
            }
            Object principal = authentication.getPrincipal();
            if (principal instanceof User) {
                User user = (User) principal;
                return user.getId() != null ? userRepository.findById(user.getId()) : Optional.of(user);
            }
            String email = null;
            if (principal instanceof UserDetails) {
                email = ((UserDetails) principal).getUsername();
            } else if (principal instanceof String && !"anonymousUser".equals(principal)) {
                email = (String) principal;
            }
            if (email != null && !email.isBlank()) {
                return userRepository.findByEmail(email);
            }
        } catch (Exception e) {
            log.debug("Impossible de résoudre l'utilisateur courant pour l'audit: {}", e.getMessage());
        }
        return Optional.empty();
    }

    private String resolveClientIp() {
        try {
            RequestAttributes attrs = RequestContextHolder.getRequestAttributes();
            if (attrs instanceof ServletRequestAttributes) {
                HttpServletRequest request = ((ServletRequestAttributes) attrs).getRequest();
                String forwardedFor = request.getHeader("X-Forwarded-For");
                if (forwardedFor != null && !forwardedFor.isBlank()) {
                    return forwardedFor.split(",")[0].trim();
                }
                String realIp = request.getHeader("X-Real-IP");
                if (realIp != null && !realIp.isBlank()) {
                    return realIp.trim();
                }
                return request.getRemoteAddr();
            }
        } catch (Exception ignored) {
            // Hors contexte HTTP (ex. tâche planifiée)
        }
        return null;
    }

    public CResponse<List<AuditLogDto>> getRecentActivity(int limit) {
        int safeLimit = Math.max(1, Math.min(limit, MAX_RECENT_LIMIT));
        Pageable pageable = PageRequest.of(0, safeLimit);
        List<AuditLogDto> recentActivities = activityLogRepository.findByOrderByCreatedAtDesc(pageable).stream()
                .map(AuditLogDto::fromEntity)
                .collect(Collectors.toList());
        return CResponse.success(recentActivities, "Recent activities retrieved successfully.");
    }

    public CResponse<?> getInstructorRecentActivity(Long instructorId, int limit) {
        Optional<User> userOptional = userRepository.findById(instructorId);
        if (userOptional.isEmpty() || userOptional.get().getInstructor() == null) {
            return CResponse.error("Instructor not found or user is not an instructor.");
        }

        int safeLimit = Math.max(1, Math.min(limit, MAX_RECENT_LIMIT));
        Pageable pageable = PageRequest.of(0, safeLimit);
        List<AuditLogDto> instructorActivities = activityLogRepository.findByUserIdOrderByCreatedAtDesc(instructorId, pageable).stream()
                .map(AuditLogDto::fromEntity)
                .collect(Collectors.toList());
        return CResponse.success(instructorActivities, "Instructor recent activities retrieved successfully.");
    }
}
