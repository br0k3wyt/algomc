# Makes sure server.properties has RCON turned on (local console) with a random password.
# Runs from start.bat before the server starts. Works on Windows PowerShell 5.1 and later.
$ErrorActionPreference = 'Stop'
$file = Join-Path (Split-Path -Parent (Split-Path -Parent $MyInvocation.MyCommand.Path)) 'server.properties'
if (-not (Test-Path $file)) { New-Item -ItemType File -Path $file | Out-Null }
$lines = @(Get-Content -LiteralPath $file)

function Get-Prop([string]$key) {
    foreach ($l in $lines) { if ($l.StartsWith("$key=")) { return $l.Substring($key.Length + 1) } }
    return $null
}
function Set-Prop([string]$key, [string]$value) {
    $found = $false
    for ($i = 0; $i -lt $lines.Count; $i++) {
        if ($lines[$i].StartsWith("$key=")) { $lines[$i] = "$key=$value"; $found = $true }
    }
    if (-not $found) { $script:lines += "$key=$value" }
}

$changed = $false
if ((Get-Prop 'enable-rcon') -ne 'true') { Set-Prop 'enable-rcon' 'true'; $changed = $true }
if (-not (Get-Prop 'rcon.port')) { Set-Prop 'rcon.port' '25575'; $changed = $true }
$pw = Get-Prop 'rcon.password'
if (-not $pw) {
    $chars = 'abcdefghijkmnopqrstuvwxyzABCDEFGHJKLMNPQRSTUVWXYZ23456789'.ToCharArray()
    $rng = New-Object System.Random
    $pw = -join (1..24 | ForEach-Object { $chars[$rng.Next($chars.Length)] })
    Set-Prop 'rcon.password' $pw
    $changed = $true
}
if ($changed) {
    $utf8 = New-Object System.Text.UTF8Encoding($false)
    [System.IO.File]::WriteAllLines($file, [string[]]$lines, $utf8)
}
