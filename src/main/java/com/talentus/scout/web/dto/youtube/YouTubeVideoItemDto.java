package com.talentus.scout.web.dto.youtube;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class YouTubeVideoItemDto {
    private String videoId;
    private String title;
    private String thumbnailUrl;
    private Instant publishedAt;
    private Integer durationSeconds;
    @Builder.Default
    private boolean embeddable = true;
}
