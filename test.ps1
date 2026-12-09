$ErrorActionPreference = 'Stop'

$projectRoot = $PSScriptRoot
$javac = 'C:\Program Files\Java\jdk-26\bin\javac.exe'
$java = 'C:\Program Files\Java\jdk-26\bin\java.exe'
$outMain = Join-Path $projectRoot 'out\main'
$outTest = Join-Path $projectRoot 'out\test'
$pgJar = Join-Path $projectRoot 'lib\postgresql-42.7.5.jar'
$junitJar = Join-Path $projectRoot 'lib\junit-platform-console-standalone-1.11.4.jar'

& (Join-Path $projectRoot 'build.ps1')
if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }

if (Test-Path -LiteralPath $outTest) { Remove-Item -LiteralPath $outTest -Recurse -Force }
New-Item -ItemType Directory -Force -Path $outTest | Out-Null

$testFiles = @(Get-ChildItem -LiteralPath (Join-Path $projectRoot 'src\test\java') -Recurse -Filter '*.java' | ForEach-Object { $_.FullName })
$argFile = Join-Path $outTest 'test_sources.txt'
$utf8NoBom = New-Object System.Text.UTF8Encoding($false)
[System.IO.File]::WriteAllLines($argFile, ($testFiles | ForEach-Object { '"' + ($_ -replace '\\', '/') + '"' }), $utf8NoBom)

try {
    & $javac -encoding UTF-8 --release 26 -cp "$outMain;$pgJar;$junitJar" -d $outTest "@$argFile"
    if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }
} finally {
    if (Test-Path -LiteralPath $argFile) { Remove-Item -LiteralPath $argFile -Force }
}

Push-Location $projectRoot
try {
    & $java "-Dfile.encoding=UTF-8" -jar $junitJar execute --class-path "$outMain;$outTest;$pgJar" --scan-class-path --details=tree
    exit $LASTEXITCODE
}
finally {
    Pop-Location
}
