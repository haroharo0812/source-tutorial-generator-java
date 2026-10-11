package sourcetutor.core.models;

import java.time.LocalDateTime;

/** 登録済みのプロジェクト 1 件（t_project 1 行）。 */
public final class ProjectSummary {
    public int projectId;
    public String projectName = "";
    public String rootPath = "";
    public String note;
    public String detectedKind;
    public int fileCount;
    public int totalLines;
    public long totalBytes;
    public LocalDateTime scannedAt;
    /** この プロジェクトから作った手順書の数。 */
    public int tutorialCount;

    @Override
    public String toString() {
        return projectId + ": " + projectName;
    }
}
