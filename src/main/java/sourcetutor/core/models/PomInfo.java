package sourcetutor.core.models;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** pom.xml 1 つを読んだ結果。 */
public final class PomInfo {
    /** pom.xml の相対パス。 */
    public String path = "pom.xml";
    public String groupId = "";
    public String artifactId = "";
    public String version = "";
    public String packaging = "jar";
    public String name = "";
    public String description = "";
    public String parentCoordinates;
    public String finalName;
    /** maven.compiler.release（無ければ source / target）。 */
    public String javaRelease;
    public String sourceEncoding;
    /** jar のマニフェストに書く起動クラス。 */
    public String mainClass;
    public final Map<String, String> properties = new LinkedHashMap<>();
    public final List<MavenDependency> dependencies = new ArrayList<>();
    public final List<MavenPlugin> plugins = new ArrayList<>();
    /** マルチモジュールの子。 */
    public final List<String> modules = new ArrayList<>();
    /** 読めなかったときの理由（正規表現で拾い直した場合など）。 */
    public String parseWarning;

    /** 所属するフォルダー（pom.xml の置き場所。ルートなら空）。 */
    public String folder() {
        int slash = path.lastIndexOf('/');
        return slash < 0 ? "" : path.substring(0, slash);
    }

    /** release を数値で（読めなければ 0）。 */
    public int javaReleaseNumber() {
        if (javaRelease == null) return 0;
        var s = javaRelease.strip();
        if (s.startsWith("1.")) s = s.substring(2);
        try {
            return Integer.parseInt(s);
        } catch (NumberFormatException ex) {
            return 0;
        }
    }

    /** 依存に groupId か artifactId の一部を含むものがあるか。 */
    public boolean hasDependency(String fragment) {
        for (var d : dependencies) {
            if (d.groupId.contains(fragment) || d.artifactId.contains(fragment)) return true;
        }
        return false;
    }

    public MavenPlugin plugin(String artifactId) {
        for (var p : plugins) if (p.artifactId.equals(artifactId)) return p;
        return null;
    }
}
