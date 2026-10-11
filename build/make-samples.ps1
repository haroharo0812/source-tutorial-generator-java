# samples\ の手順書（素材 expense-accounting-java と、このアプリ自身）を作り直す
#
#   pwsh -File build\make-samples.ps1
#
# 先に ⑦ で公式の定義を取り込んでおくと、手順書に JEP・API・Maven の最新版の補足が入る。
# 素材のフォルダーには書き込まない（読み込むだけ）。
param([string]$Material = 'C:\Users\HideoA\Desktop\Calude\expense-accounting-java')
$ErrorActionPreference = 'Stop'
$root = Split-Path -Parent $PSScriptRoot
if (-not $env:JAVA_HOME) { $env:JAVA_HOME = [Environment]::GetEnvironmentVariable('JAVA_HOME', 'Machine') }
$mvn = if ($env:MAVEN_HOME) { "$env:MAVEN_HOME\bin\mvn.cmd" } else { 'mvn.cmd' }

& $mvn -B -q -f "$root\pom.xml" package -DskipTests
if ($LASTEXITCODE -ne 0) { throw 'Maven のビルドに失敗しました' }
$cp = "$root\target\source-tutorial-generator.jar;$root\target\lib\*"
$opts = @('--enable-native-access=ALL-UNNAMED', "-Djava.library.path=$root\native", '-Dfile.encoding=UTF-8')

& java @opts -cp $cp sourcetutor.app.SampleMaker --source $Material --name ExpenseAccountingJava --out "$root\samples" --file 'サンプル_ExpenseAccountingJava'
if ($LASTEXITCODE -ne 0) { throw '素材の手順書を作れませんでした' }
& java @opts -cp $cp sourcetutor.app.SampleMaker --source $root --name SourceTutorialGeneratorJava --out "$root\samples" --file 'サンプル_SourceTutorialGeneratorJava' --exclude 'samples;screenshots'
if ($LASTEXITCODE -ne 0) { throw 'このアプリ自身の手順書を作れませんでした' }
