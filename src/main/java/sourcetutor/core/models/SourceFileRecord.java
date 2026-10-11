package sourcetutor.core.models;

import java.util.ArrayList;
import java.util.List;

/** 登録したファイル 1 件（DB の t_source_file 1 行）と、その解析結果。 */
public final class SourceFileRecord {
    public int sourceFileId;
    public int projectId;
    /** ルートからの相対パス（区切りは /）。 */
    public String relativePath = "";
    public String fileName = "";
    public String extension = "";
    public LanguageKind language = LanguageKind.UNKNOWN;
    public FileRole role = FileRole.UNKNOWN;
    /** ビルドや IDE が作るファイルか（手で作らない）。 */
    public boolean generated;
    /** 自動生成と判断した理由。 */
    public String generatedReason;
    /** 所属する Maven プロジェクト（artifactId）。 */
    public String owningModule;
    public int lineCount;
    public long byteSize;
    public String sha256;
    /** 本文。上限を超えたファイル・バイナリは null。 */
    public String content;
    /** 教える順番（1 から）。 */
    public int teachOrder;
    public CodeLayer layer = CodeLayer.OTHER;
    /** 1 行の要約。 */
    public String summary = "";

    /** 構造（クラス・メソッドなど）。 */
    public final List<CodeElement> elements = new ArrayList<>();
    /** Java の解析結果（Java 以外は null）。 */
    public JavaSyntax java;

    /** 拡張子を除いた名前。 */
    public String baseName() {
        int dot = fileName.lastIndexOf('.');
        return dot <= 0 ? fileName : fileName.substring(0, dot);
    }

    /** 置き場所のフォルダー（相対。ルート直下なら空）。 */
    public String folder() {
        int slash = relativePath.lastIndexOf('/');
        return slash < 0 ? "" : relativePath.substring(0, slash);
    }

    /** 宣言している型（入れ子を含まない一番外側）。 */
    public List<CodeElement> topTypes() {
        var list = new ArrayList<CodeElement>();
        for (var e : elements) if (e.kind.isType()) list.add(e);
        return list;
    }

    public boolean hasContent() {
        return content != null && !content.isEmpty();
    }

    /** src/test 配下か。 */
    public boolean isTestSource() {
        return relativePath.contains("src/test/");
    }

    @Override
    public String toString() {
        return relativePath;
    }
}
