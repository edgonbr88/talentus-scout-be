package com.talentus.scout.service.video.model;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.nio.file.Path;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class VideoDownloadResolution {

    public enum Status {
        READY,
        PROCESSING
    }

    private Status status;
    private String downloadUrl;
    private Path localFilePath;
    private String filename;
}
