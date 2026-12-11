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
 * Format strict demandé par la checklist SOC / SIEM QRadar :
 * id, actor_id, action, date_action, created_at
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AuditLogSiemDto {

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
    private LocalDateTime createdAt;

    public static AuditLogSiemDto fromEntity(ActivityLog log) {
        if (log == null) {
            return null;
        }
        Long resolvedActorId = log.getActorId() != null
                ? log.getActorId()
                : (log.getUser() != null ? log.getUser().getId() : null);
        LocalDateTime resolvedDateAction = log.getDateAction() != null
                ? log.getDateAction()
                : log.getCreatedAt();

        return AuditLogSiemDto.builder()
                .id(log.getId())
                .actorId(resolvedActorId)
                .action(log.getAction())
                .dateAction(resolvedDateAction)
                .createdAt(log.getCreatedAt())
                .build();
    }
}
