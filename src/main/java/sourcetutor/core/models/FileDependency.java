package sourcetutor.core.models;

/**
 * ファイル間の依存 1 件。
 *
 * @param fromPath 使う側のファイル
 * @param toPath   使われる側のファイル（外部ライブラリなら null）
 * @param kind     種類
 * @param detail   型名・座標など
 */
public record FileDependency(String fromPath, String toPath, DependencyKind kind, String detail) {
}
