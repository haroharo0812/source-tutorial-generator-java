package sourcetutor.core.models;

import java.util.ArrayList;
import java.util.List;

/** ビルドスクリプト（build.ps1 など）から読み取った、配布のしかた。 */
public final class BuildScriptInfo {
    public String path = "";
    /** jpackage を呼んでいるか。 */
    public boolean usesJpackage;
    /** --type の値（app-image / exe / msi）。 */
    public String jpackageType;
    /** --name の値。 */
    public String appName;
    /** --main-class の値。 */
    public String mainClass;
    /** --main-jar の値。 */
    public String mainJar;
    /** --icon の値。 */
    public String icon;
    /** --add-modules に並べたモジュール。 */
    public final List<String> addModules = new ArrayList<>();
    /** --java-options の値。 */
    public final List<String> javaOptions = new ArrayList<>();
    /** mvn に渡している引数（clean package など）。 */
    public final List<String> mavenGoals = new ArrayList<>();
    /** ショートカット（.lnk）を作っているか。 */
    public boolean createsShortcut;
    /** 配置先（%LOCALAPPDATA%\Programs\... など）。 */
    public String installDirectory;
    /** 読み取り専用の EXE を先に消しているか（mvn clean の失敗よけ）。 */
    public boolean removesDistBeforeClean;
    /** --add-launcher で追加の EXE を作っているか。 */
    public final List<String> extraLaunchers = new ArrayList<>();
}
