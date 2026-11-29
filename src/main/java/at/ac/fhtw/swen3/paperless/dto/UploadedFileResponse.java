package at.ac.fhtw.swen3.paperless.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;
import java.util.List;

@Getter
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class UploadedFileResponse {
    private Long id;
    private String originalFileName;
    private String fileType;
    private LocalDateTime uploadedAt;
    private String summary;
    private List<TagResponse> tags;
}
