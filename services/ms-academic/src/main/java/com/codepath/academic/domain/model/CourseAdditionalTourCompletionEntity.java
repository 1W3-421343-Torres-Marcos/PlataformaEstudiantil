package com.codepath.academic.domain.model;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

import java.io.Serializable;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

@Entity
@Table(name = "course_additional_tour_completions")
public class CourseAdditionalTourCompletionEntity {

    @EmbeddedId
    private CompletionId id;

    @Column(name = "completed_at", nullable = false)
    private Instant completedAt;

    protected CourseAdditionalTourCompletionEntity() {
    }

    public static CourseAdditionalTourCompletionEntity create(UUID tourId, UUID userId, Instant now) {
        CourseAdditionalTourCompletionEntity e = new CourseAdditionalTourCompletionEntity();
        e.id = new CompletionId(tourId, userId);
        e.completedAt = now;
        return e;
    }

    public CompletionId getId() {
        return id;
    }

    public Instant getCompletedAt() {
        return completedAt;
    }

    @Embeddable
    public static class CompletionId implements Serializable {
        @Column(name = "tour_id")
        private UUID tourId;

        @Column(name = "user_id")
        private UUID userId;

        protected CompletionId() {
        }

        public CompletionId(UUID tourId, UUID userId) {
            this.tourId = tourId;
            this.userId = userId;
        }

        public UUID getTourId() {
            return tourId;
        }

        public UUID getUserId() {
            return userId;
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof CompletionId that)) return false;
            return Objects.equals(tourId, that.tourId) && Objects.equals(userId, that.userId);
        }

        @Override
        public int hashCode() {
            return Objects.hash(tourId, userId);
        }
    }
}
