param(
    [int]$Users = 12,
    [int]$Rounds = 5,
    [bool]$ProfileChanges = $true
)

$ErrorActionPreference = "Stop"

$root = Split-Path -Parent $PSScriptRoot
Set-Location $root

$env:CLIENT_LOAD_USERS = "$Users"
$env:CLIENT_LOAD_ROUNDS = "$Rounds"
$env:CLIENT_LOAD_PROFILE_CHANGES = $(if ($ProfileChanges) { "true" } else { "false" })

Write-Host "Running $Users simulated clients for $Rounds rounds..."
& .\gradlew.bat stressTest --rerun-tasks --tests '*ClientRoutineStressTest'
