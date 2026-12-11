package com.odc.aws_learning.app.dto;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.odc.aws_learning.app.entity.ActivityLog;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

/**
 * DTO complet pour la page Audit Log Admin.
 * Inclut scrupuleusement les 5 attributs de la checklist (id, actor_id, action, date_action, created_at)
 * tout en préservant la compatibilité avec les champs UI existants (userName, resource, details, createdAt, createdBy).
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AuditLogDto {

    @JsonProperty("id")
    private Long id;

    @JsonProperty("actor_id")
    private Long actorId;

    @JsonProperty("action")
    private String action;

    @JsonProperty("date_action")
    @JsonFormat(shape = JsonFormat.Shape.STRING, pattern = "yyyy-MM-dd HH:mm:ss")
    private LocalDateTime dateAction;

    @JsonProperty("created_at")
    @JsonFormat(shape = JsonFormat.Shape.STRING, pattern = "yyyy-MM-dd HH:mm:ss")
    private LocalDateTime createdAtSnake;

    // Compatibilité ascendante avec l'interface Admin actuelle
    @JsonProperty("createdAt")
    @JsonFormat(shape = JsonFormat.Shape.STRING, pattern = "yyyy-MM-dd HH:mm:ss")
    private LocalDateTime createdAt;

    private String userName;
    private String resource;
    private String details;
    private String createdBy;
    private String ipAddress;
    private String status;

    public static AuditLogDto fromEntity(ActivityLog log) {
        if (log == null) {
            return null;
        }
        Long resolvedActorId = log.getActorId() != null
                ? log.getActorId()
                : (log.getUser() != null ? log.getUser().getId() : null);
        LocalDateTime resolvedDateAction = log.getDateAction() != null
                ? log.getDateAction()
                : log.getCreatedAt();

        return AuditLogDto.builder()
                .id(log.getId())
                .actorId(resolvedActorId)
                .action(log.getAction())
                .dateAction(resolvedDateAction)
                .createdAtSnake(log.getCreatedAt())
                .createdAt(log.getCreatedAt())
                .userName(log.getUserName())
                .resource(log.getResource())
                .details(log.getDetails())
                .createdBy(log.getCreatedBy())
                .ipAddress(log.getIpAddress())
                .status(log.getStatus() != null ? log.getStatus() : "SUCCESS")
                .build();
    }
}
