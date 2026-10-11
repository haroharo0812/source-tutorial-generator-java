package sourcetutor.core.models;

/** 一括登録の型をまとめた入れ物。 */
public final class BulkModels {
    private BulkModels() { }

    /** 候補の見つけ方。 */
    public enum CandidateKind {
        MAVEN("pom.xml あり"),
        SOURCE_ONLY("ソースのみ");

        private final String label;

        CandidateKind(String label) {
            this.label = label;
        }

        public String label() { return label; }
    }

    /** 一括登録の候補 1 件。 */
    public static final class Candidate {
        public boolean selected = true;
        public String projectName = "";
        public String path = "";
        public CandidateKind kind = CandidateKind.MAVEN;
        /** 同じルートパスが登録済み。 */
        public boolean alreadyRegistered;
        public String note = "";
    }

    /** 進捗 1 回分。 */
    public record Progress(int index, int total, String projectName, String status) {
        @Override
        public String toString() {
            return "[" + index + "/" + total + "] " + projectName + " … " + status;
        }
    }

    /** 1 件の登録結果。 */
    public static final class Result {
        public String projectName = "";
        public String path = "";
        public boolean succeeded;
        public boolean skipped;
        public int projectId;
        public int fileCount;
        public int totalLines;
        public String message = "";
    }
}
