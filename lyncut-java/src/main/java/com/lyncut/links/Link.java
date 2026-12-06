package com.lyncut.links;

import com.lyncut.shared.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

@Entity
@Table(name = "links")
public class Link extends BaseEntity {

    @Column(name = "short_code", nullable = false, unique = true, length = 32)
    private String shortCode;

    @Column(name = "target_url", nullable = false, length = 2048)
    private String targetUrl;

    @Column(name = "user_id", nullable = false)
    private String userId;

    @Column(name = "is_active", nullable = false)
    private boolean active = true;

    /**
     * Written only by the analytics flusher (a single "visit_count = visit_count + delta"
     * UPDATE). updatable = false keeps JPA from ever writing a stale value back.
     */
    @Column(name = "visit_count", nullable = false, updatable = false)
    private int visitCount;

    protected Link() {}

    public Link(String userId, String shortCode, String targetUrl) {
        this.userId = userId;
        this.shortCode = shortCode;
        this.targetUrl = targetUrl;
    }

    public String getShortCode() {
        return shortCode;
    }

    public String getTargetUrl() {
        return targetUrl;
    }

    public String getUserId() {
        return userId;
    }

    public boolean isActive() {
        return active;
    }

    public int getVisitCount() {
        return visitCount;
    }
}
