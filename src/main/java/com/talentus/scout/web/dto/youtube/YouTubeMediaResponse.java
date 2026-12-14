package com.talentus.scout.web.dto.youtube;

import com.talentus.scout.domain.enums.YouTubeSourceMode;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.util.List;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class YouTubeMediaResponse {
    private YouTubeSourceMode mode;
    private String sourceTitle;
    @Builder.Default
    private List<YouTubeVideoItemDto> videos = List.of();
    private String nextPageToken;
    private boolean hasMore;
}
