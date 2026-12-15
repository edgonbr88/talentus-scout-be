package com.talentus.scout.domain.entity;

import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.UuidGenerator;

import java.util.UUID;

@Entity
@Table(name = "sport_positions")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class SportPosition {

    @Id
    @UuidGenerator(style = UuidGenerator.Style.VERSION_7)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "sport_code", nullable = false)
    private Sport sport;

    @Column(name = "name", nullable = false, length = 80)
    private String name;

    @Builder.Default
    @Column(name = "display_order", nullable = false)
    private int displayOrder = 1;

    @Builder.Default
    @Column(name = "is_active", nullable = false)
    private boolean active = true;
}
