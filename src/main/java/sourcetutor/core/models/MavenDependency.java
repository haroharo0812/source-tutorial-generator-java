package sourcetutor.core.models;

/** pom.xml の dependency 1 件。 */
public final class MavenDependency {
    public String groupId = "";
    public String artifactId = "";
    /** ${...} を解決した版。 */
    public String version = "";
    /** pom.xml に書かれたままの版。 */
    public String rawVersion = "";
    public String scope = "compile";
    public String type = "jar";
    public String classifier;
    /** 何のための依存か（分かるものだけ）。 */
    public String purpose = "";

    public String coordinates() {
        return groupId + ":" + artifactId;
    }

    /** groupId:artifactId:version。 */
    public String gav() {
        return coordinates() + (version.isEmpty() ? "" : ":" + version);
    }

    @Override
    public String toString() {
        return gav();
    }
}
