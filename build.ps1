$ErrorActionPreference = 'Stop'

$projectRoot = $PSScriptRoot
$javac = 'C:\Program Files\Java\jdk-26\bin\javac.exe'
$srcDir = Join-Path $projectRoot 'src\main\java'
$outDir = Join-Path $projectRoot 'out\main'
$pgJar = Join-Path $projectRoot 'lib\postgresql-42.7.5.jar'

if (-not (Test-Path $javac)) {
    throw "JDK 26 javac not found at: $javac"
}
if (-not (Test-Path $pgJar)) {
    throw "PostgreSQL JDBC driver not found at: $pgJar"
}

$javaFiles = Get-ChildItem -Path $srcDir -Filter '*.java' -Recurse | ForEach-Object { $_.FullName }
if (-not $javaFiles -or $javaFiles.Count -eq 0) {
    throw "No Java source files found under: $srcDir"
}

if (Test-Path $outDir) {
    Remove-Item -Path $outDir -Recurse -Force
}
New-Item -ItemType Directory -Force -Path $outDir | Out-Null

$sourcesArgFile = Join-Path $outDir 'sources.txt'
$utf8NoBom = New-Object System.Text.UTF8Encoding($false)
[System.IO.File]::WriteAllLines($sourcesArgFile, ($javaFiles | ForEach-Object { '"' + ($_ -replace '\\', '/') + '"' }), $utf8NoBom)

try {
    & $javac -encoding UTF-8 --release 26 -cp $pgJar -d $outDir "@$sourcesArgFile"
    if ($LASTEXITCODE -ne 0) {
        exit $LASTEXITCODE
    }
}
finally {
    if (Test-Path $sourcesArgFile) {
        Remove-Item -Path $sourcesArgFile -Force
    }
}

Write-Host "Build succeeded: $($javaFiles.Count) source file(s) compiled to $outDir"
