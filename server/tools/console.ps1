# AlgoMC admin console: sends commands to the running server over RCON (localhost only).
# Works on Windows PowerShell 5.1 and later.
$ErrorActionPreference = 'Stop'
$serverDir = Split-Path -Parent (Split-Path -Parent $MyInvocation.MyCommand.Path)
$file = Join-Path $serverDir 'server.properties'
$props = @{}
if (Test-Path $file) {
    foreach ($l in Get-Content -LiteralPath $file) {
        $i = $l.IndexOf('=')
        if ($i -gt 0 -and -not $l.StartsWith('#')) { $props[$l.Substring(0, $i)] = $l.Substring($i + 1) }
    }
}
if ($props['enable-rcon'] -ne 'true' -or -not $props['rcon.password']) {
    Write-Host 'The console is not set up yet. Stop the server (type stop in its window) and start it again with start.bat.' -ForegroundColor Yellow
    exit 1
}
$port = 25575
if ($props['rcon.port']) { $port = [int]$props['rcon.port'] }

try {
    $client = New-Object System.Net.Sockets.TcpClient
    $client.Connect('127.0.0.1', $port)
} catch {
    Write-Host "Can't reach the server. Is it running? Start it with start.bat and wait for 'Done'." -ForegroundColor Yellow
    exit 1
}
$stream = $client.GetStream()

function Send-Packet([int]$id, [int]$type, [string]$body) {
    $b = [System.Text.Encoding]::UTF8.GetBytes($body)
    $ms = New-Object System.IO.MemoryStream
    $w = New-Object System.IO.BinaryWriter($ms)
    $w.Write([int](10 + $b.Length))
    $w.Write([int]$id)
    $w.Write([int]$type)
    $w.Write($b)
    $w.Write([byte]0)
    $w.Write([byte]0)
    $arr = $ms.ToArray()
    $stream.Write($arr, 0, $arr.Length)
    $stream.Flush()
}
function Read-Exact([int]$n) {
    $buf = New-Object byte[] $n
    $off = 0
    while ($off -lt $n) {
        $r = $stream.Read($buf, $off, $n - $off)
        if ($r -le 0) { throw 'The server closed the connection.' }
        $off += $r
    }
    return ,$buf
}
function Read-Packet {
    $len = [BitConverter]::ToInt32((Read-Exact 4), 0)
    $d = Read-Exact $len
    return @{ Id = [BitConverter]::ToInt32($d, 0); Body = [System.Text.Encoding]::UTF8.GetString($d, 8, [Math]::Max(0, $len - 10)) }
}

Send-Packet 1 3 $props['rcon.password']
$auth = Read-Packet
if ($auth.Id -eq -1) {
    Write-Host 'The server refused the console password. Restart the server with start.bat.' -ForegroundColor Red
    exit 1
}

Write-Host 'AlgoMC console connected. Type server commands without the slash, for example:' -ForegroundColor Green
Write-Host '  op YourName     whitelist add Name     whitelist off     list     algomc reload     notice Restart soon'
Write-Host 'Type exit to close this console (the server keeps running). Type stop to shut the server down.'
Write-Host ''
$id = 2
while ($true) {
    $line = Read-Host 'algomc'
    if ($line -eq $null) { break }
    $line = $line.Trim()
    if ($line -eq '') { continue }
    if ($line.StartsWith('/')) { $line = $line.Substring(1) }
    if ($line -eq 'exit' -or $line -eq 'quit') { break }
    Send-Packet $id 2 $line
    try {
        $resp = Read-Packet
        $text = $resp.Body -replace ([string][char]0xA7 + '.'), ''
        if ($text) { Write-Host $text } else { Write-Host '(done)' -ForegroundColor DarkGray }
    } catch {
        if ($line -eq 'stop') { Write-Host 'Server is stopping.'; break }
        throw
    }
    $id++
}
$client.Close()
