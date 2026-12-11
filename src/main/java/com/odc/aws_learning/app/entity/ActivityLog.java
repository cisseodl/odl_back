package com.odc.aws_learning.app.entity;

import com.fasterxml.jackson.annotation.JsonBackReference;
import com.fasterxml.jackson.annotation.JsonFormat;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.odc.aws_learning.auth.base.entity.BaseEntity;
import com.odc.aws_learning.auth.entities.User;

import javax.persistence.*;
import java.time.LocalDateTime;
import java.util.Objects;

@Entity
@Table(
        name = "activity_logs",
        indexes = {
                @Index(name = "idx_activity_logs_created_at", columnList = "created_at"),
                @Index(name = "idx_activity_logs_date_action", columnList = "date_action"),
                @Index(name = "idx_activity_logs_actor_date", columnList = "actor_id, date_action"),
                @Index(name = "idx_activity_logs_user_created", columnList = "user_id, created_at"),
                @Index(name = "idx_activity_logs_action_created", columnList = "action, created_at")
        }
)
public class ActivityLog extends BaseEntity {

    /**
     * Relation optionnelle vers l'utilisateur (nullable afin de préserver la piste d'audit
     * en cas de suppression d'un compte ou d'un échec de connexion sur compte inconnu).
     */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "user_id", nullable = true)
    @JsonBackReference
    private User user;

    /**
     * Identifiant de l'acteur ayant déclenché l'opération (format checklist SOC : actor_id).
     */
    @Column(name = "actor_id")
    @JsonProperty("actor_id")
    private Long actorId;

    private String userName; // Dénormalisé pour reporting & résilience après suppression

    @Column(name = "action", length = 100)
    private String action;

    private String resource; // ex. "course:12", "admin:5", "auth"

    /**
     * Date/heure exacte de l'action métier (format checklist SOC : date_action).
     */
    @Column(name = "date_action")
    @JsonProperty("date_action")
    @JsonFormat(shape = JsonFormat.Shape.STRING, pattern = "yyyy-MM-dd HH:mm:ss")
    private LocalDateTime dateAction;

    @Column(name = "ip_address", length = 64)
    private String ipAddress;

    @Column(name = "status", length = 20)
    private String status = "SUCCESS";

    @Lob
    private String details; // Détails sérialisés en JSON propre

    public ActivityLog(User user, String userName, String action, String resource, String details) {
        this(user, user != null ? user.getId() : null, userName, action, resource, details, LocalDateTime.now(), null, "SUCCESS");
    }

    public ActivityLog(User user, Long actorId, String userName, String action, String resource, String details,
                       LocalDateTime dateAction, String ipAddress, String status) {
        this.user = user;
        this.actorId = actorId != null ? actorId : (user != null ? user.getId() : null);
        this.userName = userName;
        this.action = action;
        this.resource = resource;
        this.details = details;
        this.dateAction = dateAction != null ? dateAction : LocalDateTime.now();
        this.ipAddress = ipAddress;
        this.status = status != null ? status : "SUCCESS";
    }

    public ActivityLog() {
        super();
        this.dateAction = LocalDateTime.now();
        this.status = "SUCCESS";
    }

    @PrePersist
    protected void onAuditPrePersist() {
        if (this.dateAction == null) {
            this.dateAction = this.createdAt != null ? this.createdAt : LocalDateTime.now();
        }
        if (this.actorId == null && this.user != null) {
            this.actorId = this.user.getId();
        }
        if (this.status == null || this.status.isBlank()) {
            this.status = "SUCCESS";
        }
    }

    public User getUser() {
        return user;
    }

    public void setUser(User user) {
        this.user = user;
        if (this.actorId == null && user != null) {
            this.actorId = user.getId();
        }
    }

    public Long getActorId() {
        return actorId;
    }

    public void setActorId(Long actorId) {
        this.actorId = actorId;
    }

    public String getUserName() {
        return userName;
    }

    public void setUserName(String userName) {
        this.userName = userName;
    }

    public String getAction() {
        return action;
    }

    public void setAction(String action) {
        this.action = action;
    }

    public String getResource() {
        return resource;
    }

    public void setResource(String resource) {
        this.resource = resource;
    }

    public LocalDateTime getDateAction() {
        return dateAction;
    }

    public void setDateAction(LocalDateTime dateAction) {
        this.dateAction = dateAction;
    }

    public String getIpAddress() {
        return ipAddress;
    }

    public void setIpAddress(String ipAddress) {
        this.ipAddress = ipAddress;
    }

    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
        this.status = status;
    }

    public String getDetails() {
        return details;
    }

    public void setDetails(String details) {
        this.details = details;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || getClass() != o.getClass()) return false;
        ActivityLog that = (ActivityLog) o;
        return getId() != null && Objects.equals(getId(), that.getId());
    }

    @Override
    public int hashCode() {
        return getClass().hashCode();
    }

    @Override
    public String toString() {
        return "ActivityLog{" +
                "id=" + getId() +
                ", actorId=" + actorId +
                ", userName='" + userName + '\'' +
                ", action='" + action + '\'' +
                ", resource='" + resource + '\'' +
                ", dateAction=" + dateAction +
                ", createdAt=" + getCreatedAt() +
                ", status='" + status + '\'' +
                ", ipAddress='" + ipAddress + '\'' +
                '}';
    }
}
