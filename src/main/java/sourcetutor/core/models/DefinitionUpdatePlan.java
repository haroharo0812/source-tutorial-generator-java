package sourcetutor.core.models;

import java.util.ArrayList;
import java.util.List;

/** ⑦ の STEP 1（取得して差分を見る）の結果。STEP 2（反映）はこれを受け取って DB を書き換える。 */
public final class DefinitionUpdatePlan {
    public final List<FetchResult> results = new ArrayList<>();
    public final List<LanguageKeyword> keywords = new ArrayList<>();
    public final List<LanguageFeature> features = new ArrayList<>();
    public final List<Change> changes = new ArrayList<>();
    /** 公式に載っているのに、このアプリの解析器が知らないキーワード。 */
    public final List<LanguageKeyword> unknownToParser = new ArrayList<>();
    /** 取得中のログ。 */
    public final List<String> logs = new ArrayList<>();
    /** この取得で見つけた最新の JLS の版。 */
    public String latestJls;
    /** この取得で見つけた最新の JDK（GA）。 */
    public String latestJdk;

    public boolean anySucceeded() {
        for (var r : results) if (r.succeeded) return true;
        return false;
    }

    public boolean hasChanges() {
        return !changes.isEmpty();
    }

    public int count(ChangeKind kind) {
        int n = 0;
        for (var c : changes) if (c.kind == kind) n++;
        return n;
    }

    public String summary() {
        return "追加 " + count(ChangeKind.ADDED) + " / 変更 " + count(ChangeKind.CHANGED) + " / 削除 " + count(ChangeKind.REMOVED);
    }

    /** 差分の種類。 */
    public enum ChangeKind {
        ADDED("追加"), CHANGED("変更"), REMOVED("削除");

        private final String label;

        ChangeKind(String label) {
            this.label = label;
        }

        public String label() { return label; }
    }

    /** 差分 1 件。 */
    public static final class Change {
        public ChangeKind kind = ChangeKind.ADDED;
        public String itemType = "";
        public String name = "";
        public String before;
        public String after;
        public String sourceKey = "";
    }

    /** 取得元 1 件の取得結果。 */
    public static final class FetchResult {
        public DefinitionSource source;
        public boolean succeeded;
        public String error;
        public String contentHash;
        public long byteCount;
        /** 取りに行った URL の数（JEP・Maven は複数）。 */
        public int requestCount;
        public String resolvedUrl;
        public boolean unchanged;
        public final List<LanguageKeyword> keywords = new ArrayList<>();
        public final List<LanguageFeature> features = new ArrayList<>();

        public int itemCount() {
            return keywords.size() + features.size();
        }

        public String statusText() {
            if (!succeeded) return "失敗: " + error;
            return (unchanged ? "変更なし" : "取得") + " " + itemCount() + " 件（" + requestCount + " ページ / " + String.format("%,d", byteCount) + " 文字）";
        }
    }
}
