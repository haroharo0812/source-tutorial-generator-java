package sourcetutor.core.definitions;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;

/**
 * 公式の文書を取ってくる道具。テストでは差し替えて、控えのファイルを返すようにする。
 */
@FunctionalInterface
public interface DefinitionDownloader {

    /** URL の本文を文字列で返す。200 以外は IOException。 */
    String download(String url) throws IOException, InterruptedException;

    /** java.net.http.HttpClient で取る実装。 */
    static DefinitionDownloader http(int timeoutSeconds, String userAgent) {
        var client = HttpClient.newBuilder()
                .followRedirects(HttpClient.Redirect.NORMAL)
                .connectTimeout(Duration.ofSeconds(Math.max(5, timeoutSeconds)))
                .build();
        return url -> {
            var request = HttpRequest.newBuilder(URI.create(url))
                    .timeout(Duration.ofSeconds(Math.max(5, timeoutSeconds)))
                    .header("User-Agent", userAgent == null || userAgent.isBlank() ? "SourceTutorJava/1.0 (+definition-updater)" : userAgent)
                    .GET().build();
            var response = client.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            if (response.statusCode() != 200) {
                throw new IOException("HTTP " + response.statusCode() + "（" + url + "）");
            }
            return response.body();
        };
    }
}
