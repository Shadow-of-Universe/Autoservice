$ErrorActionPreference = 'Stop'

$projectRoot = $PSScriptRoot
$java = 'C:\Program Files\Java\jdk-26\bin\java.exe'
$outDir = Join-Path $projectRoot 'out\main'
$pgJar = Join-Path $projectRoot 'lib\postgresql-42.7.5.jar'
$mainClassFile = Join-Path $outDir 'com\autoservice\Main.class'

if (-not (Test-Path $java)) {
    throw "JDK 26 java not found at: $java"
}

if (-not (Test-Path $mainClassFile)) {
    & (Join-Path $projectRoot 'build.ps1')
    if ($LASTEXITCODE -ne 0) {
        exit $LASTEXITCODE
    }
}

Push-Location $projectRoot
try {
    & $java "-Dfile.encoding=UTF-8" -cp "$outDir;$pgJar" com.autoservice.Main @args
    exit $LASTEXITCODE
}
finally {
    Pop-Location
}
