package sourcetutor.core.models;

import java.util.ArrayList;
import java.util.List;

/** .sql 1 本を読んだ結果。 */
public final class SqlScriptInfo {
    public String path = "";
    /** CREATE DATABASE している名前。 */
    public final List<String> databases = new ArrayList<>();
    /** USE している名前。 */
    public final List<String> usedDatabases = new ArrayList<>();
    public final List<Table> tables = new ArrayList<>();
    public final List<String> views = new ArrayList<>();
    public final List<String> procedures = new ArrayList<>();
    public final List<String> functions = new ArrayList<>();
    public int indexCount;
    public int insertCount;
    /** GO の数（バッチの区切り）。 */
    public int batchCount;

    /** テーブル 1 件。 */
    public static final class Table {
        public String name = "";
        public int startLine;
        public int endLine;
        public final List<Column> columns = new ArrayList<>();
        public final List<String> primaryKey = new ArrayList<>();
        /** 参照しているテーブル。 */
        public final List<String> references = new ArrayList<>();
    }

    /** 列 1 件。 */
    public static final class Column {
        public String name = "";
        public String type = "";
        public boolean nullable = true;
        public boolean identity;
        public int line;
    }
}
