package sourcetutor.core.analysis;

import sourcetutor.core.models.LogEntry;
import sourcetutor.core.models.ScanModels.ScanOptions;
import sourcetutor.core.models.ScanModels.ScanResult;
import sourcetutor.core.models.ScanModels.ScannedFile;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.Charset;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;

/**
 * フォルダーをたどってソースを読み込む。
 *
 * - 除外フォルダー（target / .git など）の中は見ない。
 * - 文字コードは BOM → UTF-8 として正しく読めるか → windows-31j（Shift_JIS）の順に決める。
 * - 上限を超えるファイルは本文を保存しない（行数とハッシュだけ持つ）。
 * - 画像や DLL は「コピーするだけのファイル」として、src / native / lib の下にあるものだけ記録する。
 */
public final class SourceScanner {
    private static final Charset SHIFT_JIS = Charset.forName("windows-31j");

    private final ScanOptions options;

    public SourceScanner(ScanOptions options) {
        this.options = options == null ? ScanOptions.defaults() : options;
    }

    /** 走査する。cancel が true になったら途中で止める（そこまでの結果を返す）。 */
    public ScanResult scan(Path root, Consumer<String> progress, AtomicBoolean cancel) {
        long started = System.currentTimeMillis();
        var result = new ScanResult();
        var abs = root.toAbsolutePath().normalize();
        result.rootPath = abs.toString();
        if (!Files.isDirectory(abs)) {
            throw new IllegalArgumentException("フォルダーが見つかりません: " + abs);
        }

        var paths = new ArrayList<Path>();
        walk(abs, abs, paths, result, cancel);
        if (cancel != null && cancel.get()) {
            result.logs.add(LogEntry.warn("走査", "中止しました（フォルダーをたどっている途中）。"));
            result.elapsedMillis = System.currentTimeMillis() - started;
            return result;
        }
        paths.sort(Comparator.comparing(p -> abs.relativize(p).toString().replace('\\', '/').toLowerCase(Locale.ROOT)));

        int i = 0;
        for (var path : paths) {
            if (cancel != null && cancel.get()) {
                result.logs.add(LogEntry.warn("走査", "中止しました（" + i + " / " + paths.size() + " 件まで読み込み）。"));
                break;
            }
            i++;
            var rel = abs.relativize(path).toString().replace('\\', '/');
            if (progress != null && (i % 25 == 0 || i == paths.size())) progress.accept("読み込み中 " + i + " / " + paths.size() + "　" + rel);
            try {
                result.files.add(read(path, rel));
            } catch (IOException | UncheckedIOException ex) {
                result.logs.add(LogEntry.error("読み込み", rel + " を読めませんでした: " + ex.getMessage()));
            }
        }
        result.elapsedMillis = System.currentTimeMillis() - started;
        result.logs.add(LogEntry.info("走査", "読み込んだファイル " + result.files.size() + " 件 / 対象外の拡張子 "
                + result.ignoredCount + " 件 / 除外したフォルダー " + result.excludedDirectoryCount + " 個（"
                + result.elapsedMillis + " ミリ秒）"));
        return result;
    }

    private void walk(Path root, Path dir, List<Path> into, ScanResult result, AtomicBoolean cancel) {
        List<Path> children;
        try (var stream = Files.list(dir)) {
            children = stream.sorted().toList();
        } catch (IOException ex) {
            result.logs.add(LogEntry.error("走査", dir + " を開けませんでした: " + ex.getMessage()));
            return;
        }
        for (var child : children) {
            if (cancel != null && cancel.get()) return;
            var name = child.getFileName().toString();
            if (Files.isDirectory(child)) {
                if (options.excludeDirectories.contains(name.toLowerCase(Locale.ROOT))) {
                    result.excludedDirectoryCount++;
                    continue;
                }
                if (Files.isSymbolicLink(child)) continue;
                walk(root, child, into, result, cancel);
            } else if (isTarget(root, child)) {
                into.add(child);
            } else {
                result.ignoredCount++;
            }
        }
    }

    /** 本文を読む対象か、または記録するバイナリか。 */
    boolean isTarget(Path root, Path file) {
        var name = file.getFileName().toString();
        var ext = extensionOf(name);
        if (options.includeExtensions.contains(ext) || options.includeExtensions.contains(name.toLowerCase(Locale.ROOT))) return true;
        if (isBinaryExtension(ext)) {
            var rel = root.relativize(file);
            var top = rel.getNameCount() > 1 ? rel.getName(0).toString().toLowerCase(Locale.ROOT) : "";
            return options.binaryRoots.contains(top);
        }
        return false;
    }

    static boolean isBinaryExtension(String ext) {
        return switch (ext) {
            case ".png", ".ico", ".jpg", ".jpeg", ".gif", ".bmp", ".dll", ".ttf", ".otf", ".svg", ".wav", ".mp3" -> true;
            default -> false;
        };
    }

    /** 拡張子（小文字・. 付き）。.gitignore のような名前は名前そのもの。 */
    public static String extensionOf(String fileName) {
        var lower = fileName.toLowerCase(Locale.ROOT);
        int dot = lower.lastIndexOf('.');
        if (dot < 0) return "";
        return lower.substring(dot);
    }

    private ScannedFile read(Path path, String rel) throws IOException {
        var f = new ScannedFile();
        f.relativePath = rel;
        f.fileName = path.getFileName().toString();
        f.extension = extensionOf(f.fileName);
        var bytes = Files.readAllBytes(path);
        f.byteSize = bytes.length;
        f.sha256 = sha256(bytes);
        if (isBinaryExtension(f.extension) || looksBinary(bytes)) {
            f.binary = true;
            f.skippedReason = "バイナリのため本文は保存しない";
            return f;
        }
        var decoded = decode(bytes);
        f.encoding = decoded.encoding;
        var text = decoded.text;
        f.lineCount = countLines(text);
        if (bytes.length > (long) options.maxFileKb * 1024) {
            f.skippedReason = "サイズ上限（" + options.maxFileKb + " KB）を超えたため本文は保存しない";
            return f;
        }
        f.content = text;
        return f;
    }

    /** 文字コードを決めて文字列にする。 */
    public static Decoded decode(byte[] bytes) {
        if (bytes.length >= 3 && (bytes[0] & 0xFF) == 0xEF && (bytes[1] & 0xFF) == 0xBB && (bytes[2] & 0xFF) == 0xBF) {
            return new Decoded(new String(bytes, 3, bytes.length - 3, StandardCharsets.UTF_8), "UTF-8（BOM 付き）");
        }
        if (bytes.length >= 2 && (bytes[0] & 0xFF) == 0xFF && (bytes[1] & 0xFF) == 0xFE) {
            return new Decoded(new String(bytes, 2, bytes.length - 2, StandardCharsets.UTF_16LE), "UTF-16LE");
        }
        if (bytes.length >= 2 && (bytes[0] & 0xFF) == 0xFE && (bytes[1] & 0xFF) == 0xFF) {
            return new Decoded(new String(bytes, 2, bytes.length - 2, StandardCharsets.UTF_16BE), "UTF-16BE");
        }
        try {
            var text = StandardCharsets.UTF_8.newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
                    .decode(ByteBuffer.wrap(bytes)).toString();
            return new Decoded(text, "UTF-8");
        } catch (CharacterCodingException ex) {
            return new Decoded(new String(bytes, SHIFT_JIS), "Shift_JIS（windows-31j）");
        }
    }

    /** 文字コード判定の結果。 */
    public record Decoded(String text, String encoding) { }

    /** NUL を含むものはバイナリとみなす（UTF-16 の BOM 付きは除く）。 */
    static boolean looksBinary(byte[] bytes) {
        if (bytes.length >= 2 && ((bytes[0] & 0xFF) == 0xFF && (bytes[1] & 0xFF) == 0xFE
                || (bytes[0] & 0xFF) == 0xFE && (bytes[1] & 0xFF) == 0xFF)) return false;
        int n = Math.min(bytes.length, 8000);
        for (int i = 0; i < n; i++) if (bytes[i] == 0) return true;
        return false;
    }

    /** 行数（最後の行が改行で終わっていても 1 行と数える）。 */
    public static int countLines(String text) {
        if (text == null || text.isEmpty()) return 0;
        int n = 1;
        for (int i = 0; i < text.length(); i++) if (text.charAt(i) == '\n') n++;
        if (text.endsWith("\n")) n--;
        return n;
    }

    public static String sha256(byte[] bytes) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException(ex);
        }
    }

    public static String sha256(String text) {
        return sha256(text.getBytes(StandardCharsets.UTF_8));
    }
}
