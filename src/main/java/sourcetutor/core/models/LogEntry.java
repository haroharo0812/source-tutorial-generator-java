package sourcetutor.core.models;

/**
 * ログ 1 件。
 *
 * @param level    情報 / 注意 / エラー
 * @param category どの処理か
 * @param message  内容
 */
public record LogEntry(String level, String category, String message) {
    public static final String INFO = "情報";
    public static final String WARN = "注意";
    public static final String ERROR = "エラー";

    public static LogEntry info(String category, String message) {
        return new LogEntry(INFO, category, message);
    }

    public static LogEntry warn(String category, String message) {
        return new LogEntry(WARN, category, message);
    }

    public static LogEntry error(String category, String message) {
        return new LogEntry(ERROR, category, message);
    }

    @Override
    public String toString() {
        return "[" + level + "] " + category + ": " + message;
    }
}
