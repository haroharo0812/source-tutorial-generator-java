package sourcetutor.core.data;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.sql.Types;
import java.time.LocalDateTime;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;

/**
 * JDBC の薄いラッパー。SQL は必ず ? のパラメータで渡す（文字列連結で組み立てない）。
 *
 * 接続を開くたびに SQL Server Browser への問い合わせとログインが走って遅いので、
 * 使い終わった接続は少しだけ取っておいて使い回す。
 */
public final class Database {
    /** 1 行を 1 つの値に写す関数。 */
    @FunctionalInterface
    public interface RowMapper<T> {
        T map(ResultSet r) throws SQLException;
    }

    /** トランザクションの中で行う処理。 */
    @FunctionalInterface
    public interface TxWork<T> {
        T run(Connection con) throws SQLException;
    }

    public static final int COMMAND_TIMEOUT_SECONDS = 300;
    private static final int MAX_IDLE = 4;

    private final String connectionString;
    private final String jdbcUrl;
    private final Deque<Connection> idle = new ArrayDeque<>();

    public Database(String connectionString) {
        this.connectionString = connectionString;
        this.jdbcUrl = ConnectionStrings.toJdbcUrl(connectionString);
    }

    public String connectionString() {
        return connectionString;
    }

    public String databaseName() {
        return ConnectionStrings.databaseOf(connectionString);
    }

    /** 接続を開く（使い終わったら close する。close すると取っておく）。 */
    public Connection open() throws SQLException {
        synchronized (idle) {
            while (!idle.isEmpty()) {
                var c = idle.pop();
                try {
                    if (!c.isClosed() && c.isValid(2)) return wrap(c);
                } catch (SQLException ignored) {
                    // 壊れた接続は捨てる
                }
                closeQuietly(c);
            }
        }
        return wrap(DriverManager.getConnection(jdbcUrl));
    }

    /** close を「取っておく」に差し替えた接続を返す。 */
    private Connection wrap(Connection raw) {
        return (Connection) java.lang.reflect.Proxy.newProxyInstance(Database.class.getClassLoader(), new Class<?>[]{Connection.class},
                (proxy, method, args) -> {
                    if (method.getName().equals("close") && (args == null || args.length == 0)) {
                        release(raw);
                        return null;
                    }
                    if (method.getName().equals("unwrap") && args != null && args.length == 1 && args[0] == Connection.class) return raw;
                    try {
                        return method.invoke(raw, args);
                    } catch (java.lang.reflect.InvocationTargetException ex) {
                        throw ex.getCause();
                    }
                });
    }

    private void release(Connection raw) throws SQLException {
        if (raw.isClosed()) return;
        try {
            if (!raw.getAutoCommit()) {
                raw.rollback();
                raw.setAutoCommit(true);
            }
        } catch (SQLException ex) {
            closeQuietly(raw);
            return;
        }
        synchronized (idle) {
            if (idle.size() < MAX_IDLE) {
                idle.push(raw);
                return;
            }
        }
        closeQuietly(raw);
    }

    /** 取っておいた接続をすべて閉じる（データベースを消す前などに呼ぶ）。 */
    public void closeIdle() {
        synchronized (idle) {
            while (!idle.isEmpty()) closeQuietly(idle.pop());
        }
    }

    private static void closeQuietly(Connection c) {
        try {
            c.close();
        } catch (SQLException ignored) {
            // 閉じられなくても続ける
        }
    }

    // ---------------------------------------------------------------- 1 回ごとに接続を開く版

    public <T> List<T> query(String sql, RowMapper<T> mapper, Object... params) throws SQLException {
        try (var con = open()) {
            return query(con, sql, mapper, params);
        }
    }

    public <T> T queryFirst(String sql, RowMapper<T> mapper, Object... params) throws SQLException {
        var list = query(sql, mapper, params);
        return list.isEmpty() ? null : list.get(0);
    }

    public int execute(String sql, Object... params) throws SQLException {
        try (var con = open()) {
            return execute(con, sql, params);
        }
    }

    public Object scalar(String sql, Object... params) throws SQLException {
        try (var con = open()) {
            return scalar(con, sql, params);
        }
    }

    public int scalarInt(String sql, Object... params) throws SQLException {
        var v = scalar(sql, params);
        return v == null ? 0 : ((Number) v).intValue();
    }

    /** トランザクションの中で実行する。例外が出たら取り消す。 */
    public <T> T inTransaction(TxWork<T> work) throws SQLException {
        try (var con = open()) {
            con.setAutoCommit(false);
            try {
                var result = work.run(con);
                con.commit();
                return result;
            } catch (SQLException | RuntimeException ex) {
                try {
                    con.rollback();
                } catch (SQLException ignored) {
                    // 取り消しに失敗しても元の例外を返す
                }
                throw ex;
            } finally {
                con.setAutoCommit(true);
            }
        }
    }

    // ---------------------------------------------------------------- 接続を渡す版

    public static <T> List<T> query(Connection con, String sql, RowMapper<T> mapper, Object... params) throws SQLException {
        try (var ps = con.prepareStatement(sql)) {
            ps.setQueryTimeout(COMMAND_TIMEOUT_SECONDS);
            bind(ps, params);
            try (var rs = ps.executeQuery()) {
                var list = new ArrayList<T>();
                while (rs.next()) list.add(mapper.map(rs));
                return list;
            }
        }
    }

    /**
     * 更新件数を返す。SET NOCOUNT ON を付けた文だと -1 になるので、件数で判断する文には付けない。
     */
    public static int execute(Connection con, String sql, Object... params) throws SQLException {
        try (var ps = con.prepareStatement(sql)) {
            ps.setQueryTimeout(COMMAND_TIMEOUT_SECONDS);
            bind(ps, params);
            return ps.executeUpdate();
        }
    }

    public static Object scalar(Connection con, String sql, Object... params) throws SQLException {
        try (var ps = con.prepareStatement(sql)) {
            ps.setQueryTimeout(COMMAND_TIMEOUT_SECONDS);
            bind(ps, params);
            try (var rs = ps.executeQuery()) {
                return rs.next() ? rs.getObject(1) : null;
            }
        }
    }

    /** INSERT して採番された値（IDENTITY）を返す。 */
    public static int insertReturningId(Connection con, String sql, Object... params) throws SQLException {
        try (var ps = con.prepareStatement(sql + "; SELECT CAST(SCOPE_IDENTITY() AS int);")) {
            ps.setQueryTimeout(COMMAND_TIMEOUT_SECONDS);
            bind(ps, params);
            boolean isResult = ps.execute();
            while (true) {
                if (isResult) {
                    try (var rs = ps.getResultSet()) {
                        if (rs.next()) return rs.getInt(1);
                    }
                } else if (ps.getUpdateCount() == -1) {
                    break;
                }
                isResult = ps.getMoreResults();
            }
            throw new SQLException("採番された値を取得できませんでした。");
        }
    }

    /** パラメータを順に入れる。null は NULL として渡す。 */
    public static void bind(PreparedStatement ps, Object... params) throws SQLException {
        if (params == null) return;
        for (int i = 0; i < params.length; i++) {
            var v = params[i];
            int idx = i + 1;
            switch (v) {
                case null -> ps.setNull(idx, Types.NVARCHAR);
                case String s -> ps.setString(idx, s);
                case Integer n -> ps.setInt(idx, n);
                case Long n -> ps.setLong(idx, n);
                case Boolean b -> ps.setBoolean(idx, b);
                case LocalDateTime t -> ps.setTimestamp(idx, Timestamp.valueOf(t));
                default -> ps.setObject(idx, v);
            }
        }
    }

    public static Integer getIntOrNull(ResultSet r, String column) throws SQLException {
        int v = r.getInt(column);
        return r.wasNull() ? null : v;
    }

    public static LocalDateTime getDateTime(ResultSet r, String column) throws SQLException {
        var t = r.getTimestamp(column);
        return t == null ? null : t.toLocalDateTime();
    }

    /**
     * 接続を試す。繋がれば null、繋がらなければ利用者向けの説明。
     */
    public String testConnection() {
        try (var con = open()) {
            con.isValid(5);
            return null;
        } catch (SQLException ex) {
            return explain(ex);
        } catch (UnsatisfiedLinkError | RuntimeException ex) {
            return "接続できませんでした: " + ex.getMessage();
        }
    }

    /** よくある接続エラーに、確かめる場所を添える。 */
    public static String explain(SQLException ex) {
        var msg = ex.getMessage() == null ? ex.toString() : ex.getMessage();
        var sb = new StringBuilder(msg);
        var lower = msg.toLowerCase();
        if (lower.contains("no suitable driver")) {
            sb.append("\n→ JDBC ドライバー（mssql-jdbc の JAR）がクラスパスにありません。");
        } else if (lower.contains("mssql-jdbc_auth") || lower.contains("java.library.path")
                || lower.contains("auth") && (lower.contains("dll") || lower.contains("library"))) {
            sb.append("\n→ Windows 統合認証の DLL（mssql-jdbc_auth-*.x64.dll）が見つかりません。起動オプションの -Djava.library.path に DLL のあるフォルダーを指定してください。");
        } else if (lower.contains("cannot open database") || lower.contains("を開けません")) {
            sb.append("\n→ データベースがまだありません。build\\setup-database.ps1 を実行してください。");
        } else if (lower.contains("tcp/ip") || lower.contains("udp") || lower.contains("connection refused") || lower.contains("browser")) {
            sb.append("\n→ SQL Server 構成マネージャーで TCP/IP を有効にし、SQL Server Browser サービスを開始してください（JDBC は TCP でしか接続できません）。");
        }
        return sb.toString();
    }
}
