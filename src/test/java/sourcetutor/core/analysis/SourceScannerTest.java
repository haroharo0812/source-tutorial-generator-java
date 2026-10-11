package sourcetutor.core.analysis;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import sourcetutor.core.models.ScanModels.ScanOptions;

import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SourceScannerTest {
    @TempDir
    Path dir;

    private void write(String rel, byte[] bytes) throws Exception {
        var p = dir.resolve(rel);
        Files.createDirectories(p.getParent());
        Files.write(p, bytes);
    }

    @Test
    void excludesTargetAndGit() throws Exception {
        write("src/A.java", "class A {}".getBytes());
        write("target/classes/A.class", new byte[]{1, 2});
        write(".git/config", "x".getBytes());
        write("target/gen/B.java", "class B {}".getBytes());
        var r = new SourceScanner(ScanOptions.defaults()).scan(dir, null, null);
        assertEquals(1, r.files.size());
        assertEquals("src/A.java", r.files.get(0).relativePath);
        assertTrue(r.excludedDirectoryCount >= 2);
    }

    @Test
    void utf8WithAndWithoutBomAndShiftJis() throws Exception {
        write("a/Bom.java", ("﻿" + "// 日本語").getBytes(StandardCharsets.UTF_8));
        write("a/Plain.java", "// 日本語".getBytes(StandardCharsets.UTF_8));
        write("a/Sjis.java", "// 日本語".getBytes(Charset.forName("windows-31j")));
        var r = new SourceScanner(ScanOptions.defaults()).scan(dir, null, null);
        for (var f : r.files) assertEquals("// 日本語", f.content, f.relativePath + " " + f.encoding);
        assertTrue(r.files.stream().anyMatch(f -> f.encoding.contains("Shift_JIS")));
        assertTrue(r.files.stream().anyMatch(f -> f.encoding.contains("BOM")));
    }

    @Test
    void binaryUnderSrcIsRecordedWithoutContent() throws Exception {
        write("src/main/resources/icon.png", new byte[]{(byte) 0x89, 'P', 'N', 'G', 0, 0});
        write("docs/shot.png", new byte[]{(byte) 0x89, 'P', 'N', 'G', 0, 0});
        var r = new SourceScanner(ScanOptions.defaults()).scan(dir, null, null);
        assertEquals(1, r.files.size());
        assertTrue(r.files.get(0).binary);
        assertNull(r.files.get(0).content);
        assertEquals(6, r.files.get(0).byteSize);
    }

    @Test
    void largeFileKeepsHashButNotContent() throws Exception {
        write("big.txt", "x".repeat(3000).getBytes());
        var o = ScanOptions.defaults();
        o.maxFileKb = 1;
        var r = new SourceScanner(o).scan(dir, null, null);
        assertNull(r.files.get(0).content);
        assertEquals(1, r.files.get(0).lineCount);
        assertEquals(64, r.files.get(0).sha256.length());
    }

    @Test
    void unknownExtensionIsIgnored() throws Exception {
        write("a.xyz", "x".getBytes());
        write("tools/ecj.jar", new byte[]{1});
        var r = new SourceScanner(ScanOptions.defaults()).scan(dir, null, null);
        assertTrue(r.files.isEmpty());
        assertEquals(2, r.ignoredCount);
    }

    @Test
    void countLines() {
        assertEquals(0, SourceScanner.countLines(""));
        assertEquals(1, SourceScanner.countLines("a"));
        assertEquals(1, SourceScanner.countLines("a\n"));
        assertEquals(2, SourceScanner.countLines("a\nb"));
    }

    @Test
    void cancelStopsReading() throws Exception {
        for (int i = 0; i < 5; i++) write("f" + i + ".txt", "x".getBytes());
        var r = new SourceScanner(ScanOptions.defaults()).scan(dir, null, new AtomicBoolean(true));
        assertTrue(r.files.isEmpty());
        assertTrue(r.logs.stream().anyMatch(l -> l.message().contains("中止")));
    }

    @Test
    void missingFolderThrows() {
        assertThrows(IllegalArgumentException.class, () -> new SourceScanner(null).scan(dir.resolve("nope"), null, null));
    }

    @Test
    void optionsParsing() {
        var o = ScanOptions.defaults();
        o.setExtensions("java; XML ,.sql");
        assertTrue(o.includeExtensions.contains(".java"));
        assertTrue(o.includeExtensions.contains(".xml"));
        o.setExcludes("Target;OUT");
        assertTrue(o.excludeDirectories.contains("target"));
        assertFalse(o.excludeDirectories.contains("node_modules"));
    }

    @Test
    void sortedByPath() throws Exception {
        write("b/Z.java", "class Z{}".getBytes());
        write("a/Y.java", "class Y{}".getBytes());
        var r = new SourceScanner(ScanOptions.defaults()).scan(dir, null, null);
        assertEquals("a/Y.java", r.files.get(0).relativePath);
    }
}
