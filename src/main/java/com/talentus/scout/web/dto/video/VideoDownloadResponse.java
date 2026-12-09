package com.talentus.scout.web.dto.video;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class VideoDownloadResponse {
    private String status;
    private String downloadUrl;
    private String filename;
    private String message;
}
