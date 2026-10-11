package sourcetutor.core.models;

/** 解説の細かさ。 */
public enum TeachingDepth {
    /** ゼロベースの初心者。用語も操作も全部書く。 */
    BEGINNER("初心者（操作も用語も全部書く）"),
    /** 一度は作ったことがある人。メンバーの一覧は省く。 */
    STANDARD("標準（要点のみ）"),
    /** 手順の骨格だけ。 */
    OUTLINE("骨格のみ");

    private final String label;

    TeachingDepth(String label) {
        this.label = label;
    }

    public String label() { return label; }
}
