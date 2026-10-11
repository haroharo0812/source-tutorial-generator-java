package sourcetutor.core.analysis;

import sourcetutor.core.models.BuildScriptInfo;

import java.util.regex.Pattern;

/**
 * ビルドスクリプト（build.ps1 / .bat / .sh）から、jpackage での EXE 化と配置のしかたを読み取る。
 *
 * PowerShell では引数を配列で渡す書き方（$jpArgs = @('--type', 'app-image', ...)）が多いので、
 * 「--オプション」の直後にある引用符つきの値を拾う。
 */
public final class BuildScriptParser {
    private BuildScriptParser() { }

    private static final Pattern OPTION_VALUE = Pattern.compile("(--[a-z][a-z-]*)['\"]?\\s*(?:,\\s*|\\s+)['\"]([^'\"]*)['\"]");
    // -DskipTests の - の前には \b が立たないので、前後を「語の文字・- 以外」で区切る
    private static final Pattern MVN_ARGS = Pattern.compile("(?<![\\w-])(clean|compile|test|package|install|verify|-DskipTests|-q|-B)(?![\\w-])");
    private static final Pattern INSTALL_DIR = Pattern.compile("(?i)(LOCALAPPDATA[^\\r\\n]*?Programs[^\\r\\n'\"]*)");

    public static BuildScriptInfo parse(String script, String path) {
        var info = new BuildScriptInfo();
        info.path = path == null ? "" : path;
        if (script == null) return info;
        var body = stripComments(script);
        info.usesJpackage = Pattern.compile("(?i)\\bjpackage(\\.exe)?\\b").matcher(body).find();

        var m = OPTION_VALUE.matcher(body);
        while (m.find()) {
            var opt = m.group(1);
            var value = m.group(2);
            switch (opt) {
                case "--type" -> info.jpackageType = value;
                case "--name" -> { if (info.appName == null) info.appName = value; }
                case "--main-class" -> info.mainClass = value;
                case "--main-jar" -> info.mainJar = value;
                case "--icon" -> info.icon = value;
                case "--add-modules" -> {
                    for (var mod : value.split(",")) {
                        var t = mod.strip();
                        if (!t.isEmpty() && !info.addModules.contains(t)) info.addModules.add(t);
                    }
                }
                case "--java-options" -> info.javaOptions.add(value);
                case "--add-launcher" -> info.extraLaunchers.add(value);
                default -> { }
            }
        }
        // --java-options を変数の配列でまとめて渡す書き方（$javaOptions = @('-Dfile.encoding=UTF-8', ...)）
        var jo = Pattern.compile("['\"](-D[\\w.]+=[^'\"]*|--enable-native-access=[^'\"]*)['\"]").matcher(body);
        while (jo.find()) if (!info.javaOptions.contains(jo.group(1))) info.javaOptions.add(jo.group(1));
        // 変数に入れた名前（$name = 'WorkflowKikanJava'）
        if (info.appName == null || info.appName.startsWith("$")) {
            var nm = Pattern.compile("\\$name\\s*=\\s*['\"]([^'\"]+)['\"]").matcher(body);
            if (nm.find()) info.appName = nm.group(1);
        }
        if (info.jpackageType == null) {
            var t = Pattern.compile("--type['\"]?\\s*(?:,\\s*)?['\"]?(app-image|exe|msi)").matcher(body);
            if (t.find()) info.jpackageType = t.group(1);
        }
        for (var line : body.split("\\R")) {
            if (line.matches("(?i).*\\bmvn(\\.cmd)?\\b.*") || line.matches("(?i).*\\$mvnArgs\\s*=.*")) {
                var a = MVN_ARGS.matcher(line);
                while (a.find()) if (!info.mavenGoals.contains(a.group(1))) info.mavenGoals.add(a.group(1));
            }
        }
        info.createsShortcut = body.contains("WScript.Shell") || body.contains("CreateShortcut") || body.contains(".lnk");
        var dir = INSTALL_DIR.matcher(body);
        if (dir.find()) info.installDirectory = "%LOCALAPPDATA%\\Programs\\" + (info.appName == null ? "（アプリ名）" : info.appName);
        info.removesDistBeforeClean = Pattern.compile("(?is)target\\\\dist.*Remove-Item|Remove-Item[^\\r\\n]*target\\\\dist").matcher(body).find()
                || Pattern.compile("(?is)foreach\\s*\\(\\$d\\s+in\\s+'target\\\\dist'").matcher(body).find();
        return info;
    }

    /** PowerShell の # コメントと <# #> を除く（引用符の中の # は残す）。 */
    static String stripComments(String script) {
        var noBlock = script.replaceAll("(?s)<#.*?#>", "");
        var sb = new StringBuilder();
        for (var line : noBlock.split("\\R", -1)) {
            char quote = 0;
            int cut = line.length();
            for (int i = 0; i < line.length(); i++) {
                char c = line.charAt(i);
                if (quote != 0) {
                    if (c == quote) quote = 0;
                } else if (c == '\'' || c == '"') {
                    quote = c;
                } else if (c == '#') {
                    cut = i;
                    break;
                }
            }
            sb.append(line, 0, cut).append('\n');
        }
        return sb.toString();
    }
}
