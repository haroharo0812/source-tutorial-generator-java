# ソースコード解説手順書ジェネレーター (Java版) : データベース SourceTutorJavaDb を作る
#
#   powershell -ExecutionPolicy Bypass -File build\setup-database.ps1
#   powershell -ExecutionPolicy Bypass -File build\setup-database.ps1 -Server ".\SQLEXPRESS"
#
# db\01_schema.sql（表）→ db\02_seed_master.sql（マスタ）の順に流す。何度実行しても同じ結果になる。
# スクリプトは BOM 無し UTF-8 なので、sqlcmd に -f 65001 を必ず付ける（付けないと日本語のコメントで構文エラーになる）。
param([string]$Server = '.\SQLEXPRESS')
$ErrorActionPreference = 'Stop'
$root = Split-Path -Parent $PSScriptRoot

$sqlcmd = Get-Command sqlcmd -ErrorAction SilentlyContinue
if (-not $sqlcmd) { throw 'sqlcmd が見つかりません。SQL Server のコマンドライン ツールを入れてください。' }

foreach ($file in 'db\01_schema.sql', 'db\02_seed_master.sql') {
    $path = Join-Path $root $file
    Write-Host "実行: $file"
    & $sqlcmd.Source -S $Server -E -b -f 65001 -i $path
    if ($LASTEXITCODE -ne 0) { throw "$file の実行に失敗しました（終了コード $LASTEXITCODE）" }
}
Write-Host 'SourceTutorJavaDb の準備ができました。'
