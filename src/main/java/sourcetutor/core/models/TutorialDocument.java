package sourcetutor.core.models;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;

/** 手順書 1 冊。 */
public final class TutorialDocument {
    public int tutorialId;
    public int projectId;
    public String title = "";
    public String subtitle;
    public String optionsJson;
    public LocalDateTime generatedAt = LocalDateTime.now();
    /** 生成にかかった時間（ミリ秒）。DB には持たない。 */
    public long elapsedMillis;

    public final List<TutorialStep> steps = new ArrayList<>();
    public final List<GlossaryEntry> terms = new ArrayList<>();

    public int stepCount() {
        return steps.size();
    }

    public int chapterCount() {
        return chapters().size();
    }

    /** 章の一覧（並び順のまま）。 */
    public List<ChapterInfo> chapters() {
        var map = new LinkedHashMap<Integer, ChapterInfo>();
        for (var s : steps) {
            var c = map.get(s.chapterNo);
            map.put(s.chapterNo, c == null
                    ? new ChapterInfo(s.chapterNo, s.chapterTitle, 1)
                    : new ChapterInfo(c.chapterNo(), c.title(), c.stepCount() + 1));
        }
        return new ArrayList<>(map.values());
    }

    /**
     * 章 1 件。
     *
     * @param chapterNo 章番号
     * @param title     章の名前
     * @param stepCount 手順の数
     */
    public record ChapterInfo(int chapterNo, String title, int stepCount) {
        @Override
        public String toString() {
            return "第 " + chapterNo + " 章　" + title + "（" + stepCount + " 手順）";
        }
    }

    @Override
    public String toString() {
        return title + "（" + stepCount() + " 手順 / " + chapterCount() + " 章）";
    }
}
