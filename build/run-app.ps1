# ソースコード解説手順書ジェネレーター (Java版) : ビルドしてそのまま起動する（開発用）
#
#   pwsh -File build\run-app.ps1                 … 画面を開く
#   pwsh -File build\run-app.ps1 --bulk          … 一括登録の画面だけを開く
#   pwsh -File build\run-app.ps1 --shots build\screenshots   … 全画面を撮って終わる
$ErrorActionPreference = 'Stop'
$root = Split-Path -Parent $PSScriptRoot
if (-not $env:JAVA_HOME) { $env:JAVA_HOME = [Environment]::GetEnvironmentVariable('JAVA_HOME', 'Machine') }
$mvn = if ($env:MAVEN_HOME) { "$env:MAVEN_HOME\bin\mvn.cmd" } else { 'mvn.cmd' }

& $mvn -B -q -f "$root\pom.xml" package -DskipTests
if ($LASTEXITCODE -ne 0) { throw 'Maven のビルドに失敗しました' }

$cp = "$root\target\source-tutorial-generator.jar;$root\target\lib\*"
& java '--enable-native-access=ALL-UNNAMED' "-Djava.library.path=$root\native" '-Dfile.encoding=UTF-8' '-Dsun.java2d.uiScale.enabled=true' -cp $cp sourcetutor.app.Program @args
