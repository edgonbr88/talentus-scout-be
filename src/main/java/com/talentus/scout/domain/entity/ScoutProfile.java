package com.talentus.scout.domain.entity;

import com.talentus.scout.domain.enums.ScoutVerificationStatus;
import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.UuidGenerator;
import org.hibernate.type.SqlTypes;

import java.time.Instant;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

@Entity
@Table(name = "scout_profiles")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ScoutProfile {

    @Id
    @UuidGenerator(style = UuidGenerator.Style.VERSION_7)
    private UUID id;

    @OneToOne(fetch = FetchType.EAGER, optional = false)
    @JoinColumn(name = "user_id", nullable = false, unique = true)
    private User user;

    @Column(name = "organization_name", nullable = false, length = 150)
    private String organizationName;

    @Column(name = "scout_role", nullable = false, length = 100)
    private String scoutRole;

    @Column(name = "credentials_document_url", nullable = false, columnDefinition = "TEXT")
    private String credentialsDocumentUrl;

    @Column(name = "id_document_type", length = 30)
    private String idDocumentType;

    @Column(name = "id_document_number", length = 50)
    private String idDocumentNumber;

    @Column(name = "id_document_url", columnDefinition = "TEXT")
    private String idDocumentUrl;

    @Column(name = "selfie_url", columnDefinition = "TEXT")
    private String selfieUrl;

    @Column(name = "linkedin_url", columnDefinition = "TEXT")
    private String linkedinUrl;

    @Column(name = "profile_photo_url", columnDefinition = "TEXT")
    private String profilePhotoUrl;

    @Builder.Default
    @Column(name = "show_in_network", nullable = false)
    private boolean showInNetwork = true;

    @Builder.Default
    @Column(name = "show_whatsapp_in_network", nullable = false)
    private boolean showWhatsappInNetwork = true;

    @Builder.Default
    @Column(name = "show_email_in_network", nullable = false)
    private boolean showEmailInNetwork = true;

    @Builder.Default
    @Column(name = "accepted_terms", nullable = false)
    private boolean acceptedTerms = false;

    @Builder.Default
    @Column(name = "terms_version", nullable = false, length = 20)
    private String termsVersion = "1.0";

    @Column(name = "terms_accepted_at")
    private Instant termsAcceptedAt;

    @Column(name = "terms_ip_address", length = 45)
    private String termsIpAddress;

    @Column(name = "terms_user_agent", columnDefinition = "TEXT")
    private String termsUserAgent;

    @Builder.Default
    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.NAMED_ENUM)
    @Column(name = "verification_status", columnDefinition = "scout_verification_status", nullable = false)
    private ScoutVerificationStatus verificationStatus = ScoutVerificationStatus.PENDING;

    @Builder.Default
    @Column(name = "bulk_import_enabled", nullable = false)
    private boolean bulkImportEnabled = false;

    @Builder.Default
    @ManyToMany(fetch = FetchType.EAGER)
    @JoinTable(
            name = "scout_profile_sports",
            joinColumns = @JoinColumn(name = "scout_profile_id"),
            inverseJoinColumns = @JoinColumn(name = "sport_code")
    )
    private Set<Sport> interestedSports = new LinkedHashSet<>();

    public List<String> getInterestedSportCodes() {
        if (interestedSports == null || interestedSports.isEmpty()) {
            return List.of();
        }
        return interestedSports.stream()
                .sorted(Comparator.comparingInt(Sport::getDisplayOrder).thenComparing(Sport::getCode))
                .map(Sport::getCode)
                .toList();
    }

    public List<String> getInterestedSportNames() {
        if (interestedSports == null || interestedSports.isEmpty()) {
            return List.of();
        }
        return interestedSports.stream()
                .sorted(Comparator.comparingInt(Sport::getDisplayOrder).thenComparing(Sport::getCode))
                .map(Sport::getName)
                .toList();
    }

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "reviewed_by_admin_id")
    private User reviewedByAdmin;

    @Column(name = "reviewed_at")
    private Instant reviewedAt;

    @Column(name = "rejection_reason", columnDefinition = "TEXT")
    private String rejectionReason;

    @Column(name = "created_at", updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @PrePersist
    protected void onCreate() {
        Instant now = Instant.now();
        if (createdAt == null) {
            createdAt = now;
        }
        if (updatedAt == null) {
            updatedAt = now;
        }
        if (verificationStatus == null) {
            verificationStatus = ScoutVerificationStatus.PENDING;
        }
    }

    @PreUpdate
    protected void onUpdate() {
        updatedAt = Instant.now();
    }
}
