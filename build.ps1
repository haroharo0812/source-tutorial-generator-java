# ソースコード解説手順書ジェネレーター (Java版) : ビルド → EXE（実行環境同梱）→ 配置 → デスクトップのショートカット
#
#   pwsh -File build.ps1              … テストを飛ばして作る
#   pwsh -File build.ps1 -RunTests    … mvn のテストも流す
#
# 配置先 : %LOCALAPPDATA%\Programs\SourceTutorJava（管理者権限は不要）
# 設定   : 配置先の app\appsettings.properties（connection=...）。無ければ .\SQLEXPRESS の SourceTutorJavaDb に Windows 統合認証で接続する。
param([switch]$RunTests)
$ErrorActionPreference = 'Stop'
$proj = $PSScriptRoot

if (-not $env:JAVA_HOME) { $env:JAVA_HOME = [Environment]::GetEnvironmentVariable('JAVA_HOME', 'Machine') }
$mvn = if ($env:MAVEN_HOME) { "$env:MAVEN_HOME\bin\mvn.cmd" } else { 'mvn.cmd' }
$jpackage = Join-Path $env:JAVA_HOME 'bin\jpackage.exe'
$name = 'SourceTutorJava'
$title = 'ソースコード解説手順書ジェネレーター (Java版)'

# 1) JAR と依存ライブラリ
# jpackage が作った EXE は読み取り専用になり mvn clean が消せずに失敗するので、先に強制削除しておく
foreach ($d in 'target\dist', 'target\jpackage-input') {
    $p = Join-Path $proj $d
    if (Test-Path $p) { Remove-Item $p -Recurse -Force }
}
$mvnArgs = @('-B', '-q', '-f', "$proj\pom.xml", 'clean', 'package')
if (-not $RunTests) { $mvnArgs += '-DskipTests' }
& $mvn @mvnArgs
if ($LASTEXITCODE -ne 0) { throw 'Maven のビルドに失敗しました' }

# 2) jpackage に渡すフォルダー : JAR・lib・統合認証の DLL・DB スクリプト
$stage = Join-Path $proj 'target\jpackage-input'
New-Item -ItemType Directory -Force $stage | Out-Null
Copy-Item "$proj\target\source-tutorial-generator.jar" $stage
Copy-Item "$proj\target\lib" "$stage\lib" -Recurse
Copy-Item "$proj\native\*.dll" $stage
Copy-Item "$proj\db" "$stage\db" -Recurse

$javaOptions = @(
    '--enable-native-access=ALL-UNNAMED',
    '-Djava.library.path=$APPDIR',
    '-Dfile.encoding=UTF-8',
    '-Dsun.java2d.uiScale.enabled=true'
)

$out = Join-Path $proj 'target\dist'
$jpArgs = @('--type', 'app-image', '--name', $name, '--app-version', '1.0.0',
    '--input', $stage, '--main-jar', 'source-tutorial-generator.jar', '--main-class', 'sourcetutor.app.Program',
    '--icon', "$proj\src\main\resources\app.ico", '--vendor', 'local',
    '--description', $title,
    '--dest', $out)
foreach ($o in $javaOptions) { $jpArgs += @('--java-options', $o) }
# 既定の実行環境には入らないモジュールを明示する（ALL-DEFAULT にすると java.sql まで抜ける）
#   java.desktop     : Swing の画面
#   java.sql         : JDBC
#   java.net.http    : ⑦ 公式から取得する HttpClient
#   java.xml         : pom.xml の読み込み（DOM）
#   jdk.localedata   : 日本語の書式（入れないと曜日などが英語になる）
#   jdk.charsets     : Shift_JIS（windows-31j）のソースを読む
#   java.naming / java.security.jgss / jdk.crypto.mscapi / jdk.crypto.cryptoki : mssql-jdbc の接続・TLS・統合認証
#   jdk.naming.dns   : 接続先の名前解決
$jpArgs += @('--add-modules', 'java.base,java.desktop,java.datatransfer,java.logging,java.management,java.naming,java.net.http,java.prefs,java.scripting,java.security.jgss,java.security.sasl,java.sql,java.transaction.xa,java.xml,jdk.accessibility,jdk.charsets,jdk.crypto.cryptoki,jdk.crypto.mscapi,jdk.localedata,jdk.naming.dns,jdk.net,jdk.unsupported,jdk.zipfs')
& $jpackage @jpArgs
if ($LASTEXITCODE -ne 0) { throw 'jpackage に失敗しました' }

# 3) 消えない場所へ配置（既存の設定ファイルは引き継ぐ）
$installDir = Join-Path $env:LOCALAPPDATA "Programs\$name"
Get-Process $name -ErrorAction SilentlyContinue | Stop-Process -Force
$keep = Join-Path ([IO.Path]::GetTempPath()) "$name-keep"
if (Test-Path $keep) { Remove-Item $keep -Recurse -Force }
New-Item -ItemType Directory -Force $keep | Out-Null
foreach ($f in 'appsettings.properties', 'error.log') {
    $p = Join-Path $installDir "app\$f"
    if (Test-Path $p) { Copy-Item $p $keep -Force }
}
if (Test-Path $installDir) { Remove-Item $installDir -Recurse -Force }
Copy-Item "$out\$name" $installDir -Recurse
Get-ChildItem $keep | ForEach-Object { Copy-Item $_.FullName (Join-Path $installDir 'app') -Force }
Remove-Item $keep -Recurse -Force
$exe = Join-Path $installDir "$name.exe"

# 4) デスクトップとスタートメニューにショートカット
$shell = New-Object -ComObject WScript.Shell
$targets = @(
    (Join-Path ([Environment]::GetFolderPath('Desktop')) "$title.lnk"),
    (Join-Path ([Environment]::GetFolderPath('Programs')) "$title.lnk")
)
foreach ($t in $targets) {
    $lnk = $shell.CreateShortcut($t)
    $lnk.TargetPath = $exe
    $lnk.WorkingDirectory = $installDir
    $lnk.IconLocation = "$exe,0"
    $lnk.Description = 'Java（Maven）のソースから、VS Code + Maven + JDK で作り直す手順書を作る'
    $lnk.Save()
}

Write-Host "配置先: $exe"
Write-Host "ショートカット: $($targets[0])"
