package sourcetutor.core.models;

import java.time.LocalDateTime;

/**
 * 手順書の一覧 1 行（本文は読まない）。
 *
 * @param tutorialId   手順書の番号
 * @param projectId    元のプロジェクト
 * @param projectName  元のプロジェクト名
 * @param title        タイトル
 * @param stepCount    手順の数
 * @param chapterCount 章の数
 * @param generatedAt  生成日時
 */
public record TutorialSummary(int tutorialId, int projectId, String projectName, String title,
                              int stepCount, int chapterCount, LocalDateTime generatedAt) {
    @Override
    public String toString() {
        return tutorialId + ": " + title + "（" + chapterCount + " 章 / " + stepCount + " 手順）";
    }
}
