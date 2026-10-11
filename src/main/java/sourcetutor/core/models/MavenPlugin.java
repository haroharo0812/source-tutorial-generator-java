package sourcetutor.core.models;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** pom.xml の plugin 1 件。 */
public final class MavenPlugin {
    public String groupId = "org.apache.maven.plugins";
    public String artifactId = "";
    public String version = "";
    /** 実行するゴール（execution の goal をすべて）。 */
    public final List<String> goals = new ArrayList<>();
    /** execution の id → phase。 */
    public final Map<String, String> executions = new LinkedHashMap<>();
    /** configuration の中で、手順書で触れておきたい値（mainClass、outputDirectory、argLine など）。 */
    public final Map<String, String> notableConfig = new LinkedHashMap<>();

    public String coordinates() {
        return groupId + ":" + artifactId;
    }

    @Override
    public String toString() {
        return coordinates() + (version.isEmpty() ? "" : ":" + version);
    }
}
