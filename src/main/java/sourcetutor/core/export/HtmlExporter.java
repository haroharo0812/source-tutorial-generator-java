package sourcetutor.core.export;

import sourcetutor.core.models.GlossaryEntry;
import sourcetutor.core.models.TutorialDocument;
import sourcetutor.core.models.TutorialStep;

import java.time.format.DateTimeFormatter;
import java.util.Comparator;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 手順書を 1 枚の HTML に書き出す。外部のファイルを読まないので、そのままブラウザーで開ける。
 *
 * 左に目次（キーワードの絞り込み・進捗）、右に本文。チェックした手順はブラウザーの localStorage に覚える。
 * 外部リンクは新しいタブで開く（target="_blank" rel="noopener"）。
 *
 * 13 万行のソースでも重くなりすぎないよう、行番号は 1 行ごとのタグにせず、
 * 番号だけの列（pre）とコードの列（pre）を横に並べる。手順の箱には content-visibility:auto を付け、
 * 画面に見えている部分だけを描かせる。
 */
public final class HtmlExporter {
    private HtmlExporter() { }

    private static final Pattern URL = Pattern.compile("https?://[^\\s、。）)\"'<>]+");
    private static final DateTimeFormatter STAMP = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");

    public static String export(TutorialDocument doc) {
        var sb = new StringBuilder(1 << 20);
        sb.append("<!DOCTYPE html>\n<html lang=\"ja\">\n<head>\n<meta charset=\"utf-8\">\n");
        sb.append("<meta name=\"viewport\" content=\"width=device-width, initial-scale=1\">\n");
        sb.append("<title>").append(html(doc.title)).append("</title>\n");
        appendStyle(sb);
        sb.append("</head>\n<body>\n");
        sb.append("<header class=\"page-header\">\n<h1>").append(html(doc.title)).append("</h1>\n");
        if (doc.subtitle != null && !doc.subtitle.isBlank()) sb.append("<p class=\"subtitle\">").append(html(doc.subtitle)).append("</p>\n");
        sb.append("<p class=\"meta\">生成日時 ").append(doc.generatedAt == null ? "" : html(doc.generatedAt.format(STAMP)))
                .append(" ／ ").append(doc.chapterCount()).append(" 章 ／ ").append(doc.stepCount()).append(" 手順</p>\n</header>\n");
        sb.append("<div class=\"layout\">\n<nav class=\"toc\">\n");
        sb.append("<input type=\"search\" id=\"filter\" placeholder=\"キーワードで絞り込み（例: record、JDBC、FormBase）\">\n");
        sb.append("<p class=\"progress\" id=\"progress\"></p>\n");
        for (var c : doc.chapters()) {
            sb.append("<details class=\"toc-chapter\"").append(c.chapterNo() <= 3 ? " open" : "").append("><summary><a href=\"#chapter-").append(c.chapterNo()).append("\">")
                    .append(c.chapterNo()).append(". ").append(html(c.title())).append("</a> <span class=\"count\">").append(c.stepCount()).append("</span></summary><ul>\n");
            for (var s : doc.steps) {
                if (s.chapterNo != c.chapterNo()) continue;
                sb.append("<li").append(s.generated ? " class=\"generated\"" : "").append("><a href=\"#step-").append(s.stepNo).append("\">")
                        .append(html(s.stepLabel)).append(' ').append(html(s.title)).append("</a></li>\n");
            }
            sb.append("</ul></details>\n");
        }
        sb.append("</nav>\n<main class=\"content\">\n");
        int current = -1;
        for (var s : doc.steps) {
            if (s.chapterNo != current) {
                if (current >= 0) sb.append("</section>\n");
                current = s.chapterNo;
                sb.append("<section class=\"chapter\" id=\"chapter-").append(s.chapterNo).append("\">\n<h2>第 ").append(s.chapterNo).append(" 章　")
                        .append(html(s.chapterTitle)).append("</h2>\n");
            }
            appendStep(sb, s);
        }
        if (current >= 0) sb.append("</section>\n");
        if (!doc.terms.isEmpty()) {
            sb.append("<section class=\"chapter\" id=\"appendix\">\n<h2>付録　用語一覧</h2>\n");
            sb.append("<table class=\"terms\"><thead><tr><th>用語</th><th>分類</th><th>説明</th></tr></thead><tbody>\n");
            doc.terms.stream().sorted(Comparator.comparing(GlossaryEntry::term)).forEach(t ->
                    sb.append("<tr><td>").append(html(t.term())).append("</td><td>").append(html(t.category())).append("</td><td>")
                            .append(linkify(t.description())).append("</td></tr>\n"));
            sb.append("</tbody></table>\n</section>\n");
        }
        sb.append("</main>\n</div>\n");
        appendScript(sb);
        sb.append("</body>\n</html>\n");
        return sb.toString();
    }

    private static void appendStep(StringBuilder sb, TutorialStep s) {
        sb.append("<article class=\"step").append(s.generated ? " generated" : "").append("\" id=\"step-").append(s.stepNo).append("\">\n<h3>");
        sb.append("<label><input type=\"checkbox\" class=\"done\" data-step=\"").append(s.stepNo).append("\"> <span class=\"label\">")
                .append(html(s.stepLabel)).append("</span> ").append(html(s.title)).append("</label>");
        sb.append("<span class=\"kind\">").append(html(s.kind.label())).append("</span>");
        if (s.generated) sb.append("<span class=\"badge\">自動生成／手で作らない</span>");
        sb.append("</h3>\n");
        if (s.goal != null && !s.goal.isBlank()) sb.append("<p class=\"goal\"><b>ねらい</b>　").append(linkify(s.goal)).append("</p>\n");
        if (s.targetPath != null && !s.targetPath.isBlank()) sb.append("<p class=\"target\">対象ファイル: <code>").append(html(s.targetPath)).append("</code></p>\n");
        if (s.body != null && !s.body.isBlank()) sb.append("<div class=\"body\">").append(linkify(s.body)).append("</div>\n");
        if (!s.operations.isEmpty()) {
            sb.append("<h4>").append(html(s.operationsTitle)).append("</h4>\n<ol class=\"operations\">\n");
            for (var op : s.operations) {
                sb.append("<li").append(op.startsWith("※") ? " class=\"note\"" : "").append(">").append(linkify(op)).append("</li>\n");
            }
            sb.append("</ol>\n");
        }
        if (s.codeBlock != null && !s.codeBlock.isEmpty()) {
            var code = s.codeBlock.replace("\r\n", "\n");
            if (code.endsWith("\n")) code = code.substring(0, code.length() - 1);
            int lines = 1;
            for (int i = 0; i < code.length(); i++) if (code.charAt(i) == '\n') lines++;
            sb.append("<h4>入力するコード　<span class=\"lines\">").append(lines).append(" 行</span>")
                    .append("<button type=\"button\" class=\"copy\" data-target=\"code-").append(s.stepNo).append("\">コピー</button></h4>\n");
            sb.append("<div class=\"code\"><pre class=\"ln\">");
            for (int i = 1; i <= lines; i++) sb.append(i).append('\n');
            sb.append("</pre><pre class=\"src\"><code id=\"code-").append(s.stepNo).append("\">").append(html(code)).append("</code></pre></div>\n");
        }
        if (s.explanation != null && !s.explanation.isBlank()) {
            sb.append("<h4>コードの解説</h4>\n<div class=\"explain\">").append(linkify(s.explanation)).append("</div>\n");
        }
        if (!s.checkPoints.isEmpty()) {
            sb.append("<h4>確認</h4>\n<ul class=\"checks\">\n");
            for (var c : s.checkPoints) sb.append("<li>").append(linkify(c)).append("</li>\n");
            sb.append("</ul>\n");
        }
        if (!s.pitfalls.isEmpty()) {
            sb.append("<h4>つまずきやすい点</h4>\n<ul class=\"pitfalls\">\n");
            for (var p : s.pitfalls) sb.append("<li>").append(linkify(p)).append("</li>\n");
            sb.append("</ul>\n");
        }
        sb.append("</article>\n");
    }

    private static void appendStyle(StringBuilder sb) {
        sb.append("<style>\n")
          .append(":root{--fg:#1f2328;--muted:#6b7280;--line:#d8dee4;--bg:#ffffff;--accent:#1f5f8b;--code-bg:#f6f8fa;--gen:#8a6d1f;--gen-bg:#fff8e1;}\n")
          .append("*{box-sizing:border-box;}\n")
          .append("body{margin:0;font-family:'Yu Gothic UI','Meiryo',sans-serif;color:var(--fg);background:var(--bg);line-height:1.8;}\n")
          .append(".page-header{padding:24px 32px;border-bottom:3px solid var(--accent);}\n")
          .append(".page-header h1{margin:0 0 4px;font-size:1.6rem;}\n")
          .append(".subtitle{margin:0;color:var(--muted);}\n.meta{margin:8px 0 0;color:var(--muted);font-size:.85rem;}\n")
          .append(".layout{display:flex;align-items:flex-start;}\n")
          .append(".toc{width:340px;flex:0 0 340px;position:sticky;top:0;max-height:100vh;overflow:auto;padding:16px;border-right:1px solid var(--line);font-size:.85rem;}\n")
          .append(".toc input{width:100%;padding:6px 8px;margin-bottom:8px;border:1px solid var(--line);border-radius:4px;}\n")
          .append(".toc .progress{margin:0 0 8px;color:var(--accent);font-weight:bold;}\n")
          .append(".toc-chapter{margin-top:6px;}\n.toc-chapter summary{cursor:pointer;}\n")
          .append(".toc-chapter summary a{font-weight:bold;color:var(--accent);text-decoration:none;}\n.toc .count{color:var(--muted);font-size:.75rem;}\n")
          .append(".toc ul{list-style:none;margin:4px 0 0;padding-left:12px;}\n.toc li{margin:2px 0;}\n")
          .append(".toc li a{color:var(--fg);text-decoration:none;}\n.toc li a:hover{text-decoration:underline;}\n.toc li.generated a{color:var(--gen);}\n")
          .append(".content{flex:1 1 auto;min-width:0;padding:16px 32px 80px;}\n")
          .append(".chapter>h2{margin-top:32px;padding:8px 12px;background:var(--accent);color:#fff;border-radius:4px;font-size:1.2rem;}\n")
          .append(".step{border:1px solid var(--line);border-radius:6px;padding:12px 16px;margin:16px 0;content-visibility:auto;contain-intrinsic-size:auto 600px;}\n")
          .append(".step.generated{background:var(--gen-bg);border-color:#e6cf8b;}\n.step.done{opacity:.55;}\n")
          .append(".step h3{margin:0 0 8px;font-size:1.05rem;display:flex;flex-wrap:wrap;gap:8px;align-items:center;}\n")
          .append(".step h3 .label{color:var(--accent);}\n.step h3 label{cursor:pointer;flex:1 1 auto;}\n")
          .append(".kind{font-size:.7rem;padding:2px 6px;border:1px solid var(--line);border-radius:10px;color:var(--muted);}\n")
          .append(".badge{font-size:.7rem;padding:2px 6px;border-radius:10px;background:var(--gen);color:#fff;}\n")
          .append(".goal{margin:4px 0 8px;}\n.target{margin:0 0 8px;font-size:.85rem;color:var(--muted);}\n")
          .append("h4{margin:14px 0 4px;font-size:.95rem;border-left:4px solid var(--accent);padding-left:8px;display:flex;gap:8px;align-items:center;}\n")
          .append(".lines{font-weight:normal;color:var(--muted);font-size:.8rem;}\n")
          .append("button.copy{font-size:.75rem;padding:1px 8px;border:1px solid var(--line);border-radius:4px;background:#fff;cursor:pointer;}\n")
          .append("ol.operations{margin:4px 0;padding-left:24px;}\nol.operations li.note{list-style:none;margin-left:-18px;color:var(--muted);}\n")
          .append(".code{display:flex;background:var(--code-bg);border:1px solid var(--line);border-radius:4px;max-height:640px;overflow:auto;font-size:.82rem;line-height:1.5;}\n")
          .append(".code pre{margin:0;padding:10px 8px;}\n.code pre.ln{color:#9aa4ae;text-align:right;user-select:none;border-right:1px solid var(--line);position:sticky;left:0;background:var(--code-bg);}\n")
          .append(".code pre.src{flex:1 1 auto;}\n")
          .append("code,pre{font-family:Consolas,'BIZ UDGothic','MS Gothic',monospace;}\n")
          .append(".body,.explain{white-space:pre-wrap;overflow-wrap:anywhere;}\n")
          .append(".explain{background:#fbfcfd;border:1px dashed var(--line);border-radius:4px;padding:8px 12px;font-size:.9rem;}\n")
          .append("ul.checks li{list-style:'☐ ';}\nul.pitfalls li{list-style:'⚠ ';}\n")
          .append("table.terms{border-collapse:collapse;width:100%;font-size:.85rem;}\n")
          .append("table.terms th,table.terms td{border:1px solid var(--line);padding:6px 8px;text-align:left;vertical-align:top;}\ntable.terms th{background:var(--code-bg);}\n")
          .append(".hidden{display:none;}\n")
          .append("@media print{.toc{display:none;}.content{padding:0;}.step{page-break-inside:avoid;content-visibility:visible;}.code{max-height:none;}button.copy{display:none;}}\n")
          .append("@media (max-width:900px){.layout{display:block;}.toc{width:auto;position:static;max-height:none;border-right:none;border-bottom:1px solid var(--line);}}\n")
          .append("</style>\n");
    }

    private static void appendScript(StringBuilder sb) {
        sb.append("<script>\n(function(){\n")
          .append("  var steps = Array.prototype.slice.call(document.querySelectorAll('.step'));\n")
          .append("  var boxes = Array.prototype.slice.call(document.querySelectorAll('input.done'));\n")
          .append("  var progress = document.getElementById('progress');\n")
          .append("  var key = 'sourcetutor-java:' + document.title;\n")
          .append("  function load(){ try { return JSON.parse(localStorage.getItem(key)) || {}; } catch(e){ return {}; } }\n")
          .append("  function save(state){ try { localStorage.setItem(key, JSON.stringify(state)); } catch(e){} }\n")
          .append("  var state = load();\n")
          .append("  function render(){ var done = 0; boxes.forEach(function(box){ var c = !!state[box.dataset.step]; box.checked = c; box.closest('.step').classList.toggle('done', c); if (c) { done++; } });\n")
          .append("    if (progress) { progress.textContent = '進捗 ' + done + ' / ' + boxes.length; } }\n")
          .append("  boxes.forEach(function(box){ box.addEventListener('change', function(){ state[box.dataset.step] = box.checked; save(state); render(); }); });\n")
          .append("  render();\n")
          .append("  var filter = document.getElementById('filter');\n")
          .append("  if (filter) { var timer = null; filter.addEventListener('input', function(){ clearTimeout(timer); timer = setTimeout(function(){\n")
          .append("    var word = filter.value.trim().toLowerCase();\n")
          .append("    steps.forEach(function(step){ var hit = word.length === 0 || step.textContent.toLowerCase().indexOf(word) >= 0; step.classList.toggle('hidden', !hit); });\n")
          .append("  }, 250); }); }\n")
          .append("  document.addEventListener('click', function(e){ var b = e.target.closest('button.copy'); if (!b) { return; }\n")
          .append("    var code = document.getElementById(b.dataset.target); if (!code || !navigator.clipboard) { return; }\n")
          .append("    navigator.clipboard.writeText(code.textContent).then(function(){ b.textContent = 'コピーしました'; setTimeout(function(){ b.textContent = 'コピー'; }, 1500); }); });\n")
          .append("})();\n</script>\n");
    }

    static String html(String text) {
        if (text == null) return "";
        var sb = new StringBuilder(text.length() + 16);
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            switch (c) {
                case '&' -> sb.append("&amp;");
                case '<' -> sb.append("&lt;");
                case '>' -> sb.append("&gt;");
                case '"' -> sb.append("&quot;");
                default -> sb.append(c);
            }
        }
        return sb.toString();
    }

    /** 本文の URL をリンクにする（外部リンクは新しいタブで開く）。 */
    static String linkify(String text) {
        var escaped = html(text);
        var m = URL.matcher(escaped);
        var sb = new StringBuilder();
        while (m.find()) {
            var url = m.group();
            m.appendReplacement(sb, Matcher.quoteReplacement("<a href=\"" + url + "\" target=\"_blank\" rel=\"noopener\">" + url + "</a>"));
        }
        m.appendTail(sb);
        return sb.toString();
    }
}
