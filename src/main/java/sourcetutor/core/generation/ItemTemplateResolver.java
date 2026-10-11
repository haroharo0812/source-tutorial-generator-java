package sourcetutor.core.generation;

import sourcetutor.core.models.ItemTemplate;
import sourcetutor.core.models.SourceFileRecord;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * 「このファイルは VS Code でどうやって作るか」を、ファイル名 → 役割 → 拡張子 の順に m_item_template から引く。
 * マスタが空（DB を使わないテストなど）のときは、同じ内容の既定値を使う。
 */
public final class ItemTemplateResolver {
    private final List<ItemTemplate> templates;

    public ItemTemplateResolver(List<ItemTemplate> templates) {
        this.templates = new ArrayList<>(templates == null || templates.isEmpty() ? defaults() : templates);
        this.templates.sort(Comparator.comparingInt(ItemTemplate::priority));
    }

    public ItemTemplateResolver() {
        this(null);
    }

    public ItemTemplate resolve(SourceFileRecord file) {
        for (var t : templates) if (t.matchKind().equals("filename") && t.matchValue().equalsIgnoreCase(file.fileName)) return t;
        for (var t : templates) if (t.matchKind().equals("role") && t.matchValue().equals(file.role.name())) return t;
        for (var t : templates) if (t.matchKind().equals("extension") && t.matchValue().equalsIgnoreCase(file.extension)) return t;
        for (var t : templates) if (t.matchKind().equals("extension") && t.matchValue().equals("*")) return t;
        return ItemTemplate.fallback();
    }

    /** db/02_seed_master.sql と同じ内容（DB 無しで動かすとき用）。 */
    public static List<ItemTemplate> defaults() {
        var newJava = "エクスプローラーで {folder} を右クリック > [New Java File] > [%s]";
        var newFile = "エクスプローラーで {folder} を右クリック > [新しいファイル...] > ファイル名を入力";
        return List.of(
                new ItemTemplate("filename", "module-info.java", "Java", "New File", "エクスプローラーで src/main/java を右クリック > [新しいファイル...] > module-info.java と入力", 10, "モジュールを使うときだけ必要。"),
                new ItemTemplate("filename", "package-info.java", "Java", "New File", "エクスプローラーで {folder} を右クリック > [新しいファイル...] > package-info.java と入力", 10, "パッケージの説明（Javadoc）だけを書くファイル。"),
                new ItemTemplate("role", "CLASS", "Java", "Class", newJava.formatted("Class"), 50, "名前を入れて Enter を押すと、package 文とクラスの枠が入った状態で開く。"),
                new ItemTemplate("role", "INTERFACE", "Java", "Interface", newJava.formatted("Interface"), 50, ""),
                new ItemTemplate("role", "ENUM", "Java", "Enum", newJava.formatted("Enum"), 50, ""),
                new ItemTemplate("role", "RECORD", "Java", "Record", newJava.formatted("Record"), 50, "record は JDK 16 以降。pom.xml の maven.compiler.release が 16 未満だと赤い波線になる。"),
                new ItemTemplate("role", "ANNOTATION", "Java", "Annotation", newJava.formatted("Annotation"), 50, ""),
                new ItemTemplate("role", "EXCEPTION", "Java", "Class", newJava.formatted("Class"), 50, "例外クラスは Exception か RuntimeException を継承する。"),
                new ItemTemplate("role", "SWING_WINDOW", "Java", "Class", newJava.formatted("Class"), 40, "VS Code には画面デザイナーが無いので、画面の部品はコードで並べる（このファイルの中身がそのまま画面の設計図になる）。"),
                new ItemTemplate("role", "SWING_COMPONENT", "Java", "Class", newJava.formatted("Class"), 40, "画面部品もコードで組む。見た目は画面を開いて確かめる。"),
                new ItemTemplate("role", "ENTRY_POINT", "Java", "Class", newJava.formatted("Class"), 30, "クラスの中で main と入力して Ctrl+Space を押すと、main メソッドのひな形が入る。"),
                new ItemTemplate("role", "TEST", "Java", "Class", newJava.formatted("Class"), 30, "テストは src/test/java の、テストする相手と同じパッケージに作る。"),
                new ItemTemplate("role", "BINARY_ASSET", "Binary", "Copy", "元のファイルをエクスプローラー（Windows）でコピーし、VS Code のエクスプローラーの {folder} へ貼り付ける", 30, "画像・アイコン・DLL は文字で書けないので、元のファイルをコピーする。"),
                new ItemTemplate("extension", "*", "Text", "New File", newFile, 999, ""));
    }
}
