package sourcetutor;

import sourcetutor.core.definitions.DefinitionDownloader;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

/**
 * 公式のページの代わりに、src/test/resources/official の控えを返す（通信しないで ⑦ を試す）。
 * 知らない URL は HTTP 404 として失敗させる。
 */
public final class FakeDownloader implements DefinitionDownloader {
    private final Map<String, String> pages = new HashMap<>();
    public final List<String> requested = new ArrayList<>();
    /** 本文を書き換える（公式の構成が変わった場合を作る）。 */
    public Function<String, String> rewrite = Function.identity();

    public static FakeDownloader official() {
        var d = new FakeDownloader();
        d.put("https://docs.oracle.com/javase/specs/", "javase-specs-index.html");
        d.put("https://openjdk.org/projects/jdk/", "openjdk-jdk-releases.html");
        d.put("https://docs.oracle.com/javase/specs/jls/se27/html/jls-3.html", "jls-se27-ch3.html");
        for (int v = 10; v <= 28; v++) d.put("https://openjdk.org/projects/jdk/" + v + "/", "openjdk-jdk-" + v + ".html");
        d.put("https://docs.oracle.com/en/java/javase/27/docs/api/element-list", "javase-25-element-list.txt");
        d.put("https://docs.oracle.com/en/java/javase/27/docs/api/type-search-index.js", "javase-25-type-search-index.js");
        d.put("https://repo.maven.apache.org/maven2/com/microsoft/sqlserver/mssql-jdbc/maven-metadata.xml", "maven-metadata-mssql-jdbc.xml");
        d.put("https://repo.maven.apache.org/maven2/org/junit/jupiter/junit-jupiter/maven-metadata.xml", "maven-metadata-junit-jupiter.xml");
        d.put("https://repo.maven.apache.org/maven2/org/apache/maven/plugins/maven-compiler-plugin/maven-metadata.xml", "maven-metadata-maven-compiler-plugin.xml");
        return d;
    }

    public void put(String url, String fixture) {
        pages.put(url, TestSupport.official(fixture));
    }

    public void putText(String url, String text) {
        pages.put(url, text);
    }

    public void remove(String url) {
        pages.remove(url);
    }

    @Override
    public String download(String url) throws IOException {
        requested.add(url);
        var page = pages.get(url);
        if (page == null) throw new IOException("HTTP 404（" + url + "）");
        return rewrite.apply(page);
    }
}
