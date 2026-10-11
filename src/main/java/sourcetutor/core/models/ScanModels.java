package sourcetutor.core.models;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/** 読み込み（走査）に関する型をまとめた入れ物。 */
public final class ScanModels {
    private ScanModels() { }

    /** 走査の条件。 */
    public static final class ScanOptions {
        /** 本文を読む拡張子（小文字・. 付き）。 */
        public final Set<String> includeExtensions = new LinkedHashSet<>();
        /** 中を見ないフォルダー名（大文字小文字は区別しない）。 */
        public final Set<String> excludeDirectories = new LinkedHashSet<>();
        /** バイナリを「コピーするファイル」として記録するフォルダー（ルート直下の名前）。 */
        public final Set<String> binaryRoots = new LinkedHashSet<>();
        /** これより大きいファイルは本文を保存しない（KB）。 */
        public int maxFileKb = 1024;

        public static final String DEFAULT_EXTENSIONS =
                ".java;.xml;.sql;.properties;.json;.yml;.yaml;.md;.txt;.ps1;.psm1;.bat;.cmd;.sh;.py;.html;.css;.js;.mf;.gitignore;.gitattributes;.fxml";
        public static final String DEFAULT_EXCLUDES =
                "target;.git;.idea;.vscode;.settings;node_modules;out;bin;.gradle";
        public static final String DEFAULT_BINARY_ROOTS = "src;native;lib";

        /** 既定の条件。 */
        public static ScanOptions defaults() {
            var o = new ScanOptions();
            o.setExtensions(DEFAULT_EXTENSIONS);
            o.setExcludes(DEFAULT_EXCLUDES);
            o.setBinaryRoots(DEFAULT_BINARY_ROOTS);
            return o;
        }

        public void setExtensions(String semicolonList) {
            includeExtensions.clear();
            for (var s : split(semicolonList)) includeExtensions.add(s.startsWith(".") ? s.toLowerCase() : "." + s.toLowerCase());
        }

        public void setExcludes(String semicolonList) {
            excludeDirectories.clear();
            for (var s : split(semicolonList)) excludeDirectories.add(s.toLowerCase());
        }

        public void setBinaryRoots(String semicolonList) {
            binaryRoots.clear();
            for (var s : split(semicolonList)) binaryRoots.add(s.toLowerCase());
        }

        private static List<String> split(String s) {
            var list = new ArrayList<String>();
            if (s == null) return list;
            for (var p : s.split("[;,]")) {
                var t = p.strip();
                if (!t.isEmpty()) list.add(t);
            }
            return list;
        }
    }

    /** 読み込んだファイル 1 件。 */
    public static final class ScannedFile {
        public String relativePath = "";
        public String fileName = "";
        public String extension = "";
        public long byteSize;
        public String sha256;
        /** 本文（バイナリ・上限超えは null）。 */
        public String content;
        public String encoding;
        public int lineCount;
        public boolean binary;
        /** 本文を保存しなかった理由。 */
        public String skippedReason;
    }

    /** 走査の結果。 */
    public static final class ScanResult {
        public String rootPath = "";
        public final List<ScannedFile> files = new ArrayList<>();
        public final List<LogEntry> logs = new ArrayList<>();
        /** 拡張子が対象外で読まなかったファイルの数。 */
        public int ignoredCount;
        /** 除外フォルダーとして飛ばした数。 */
        public int excludedDirectoryCount;
        public long elapsedMillis;
    }
}
