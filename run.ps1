$ErrorActionPreference = "Stop"
$Root = Split-Path -Parent $MyInvocation.MyCommand.Path
Set-Location $Root

if (!(Test-Path "out")) {
    New-Item -ItemType Directory -Path "out" | Out-Null
}

Write-Host "Compiling BloomCare Postpartum Tracker..."
$Sources = Get-ChildItem -Path "src" -Recurse -Filter "*.java" | ForEach-Object { $_.FullName }
javac -d "out" $Sources
if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }

$Port = if ($args.Count -gt 0) { $args[0] } else { "8080" }
Write-Host "Starting BloomCare on http://127.0.0.1:$Port ..."
java -cp "out" com.bloomcare.Main $Port
