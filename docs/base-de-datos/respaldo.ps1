param(
    [string]$Database = 'reposys',
    [string]$User = $(if ($env:REPOSYS_DB_USER) { $env:REPOSYS_DB_USER } else { 'reposys_app' }),
    [string]$HostName = 'localhost',
    [int]$Port = 5432,
    [string]$OutputDirectory = '.'
)
$ErrorActionPreference = 'Stop'
if ([string]::IsNullOrWhiteSpace($env:REPOSYS_DB_PASSWORD)) {
    throw 'Defina REPOSYS_DB_PASSWORD en el entorno antes de ejecutar el respaldo.'
}
$env:PGPASSWORD = $env:REPOSYS_DB_PASSWORD
try {
    $stamp = Get-Date -Format 'yyyyMMdd_HHmmss'
    $path = Join-Path $OutputDirectory "${Database}_${stamp}.dump"
    & pg_dump --host $HostName --port $Port --username $User --format=custom --file $path $Database
    if ($LASTEXITCODE -ne 0) { throw "pg_dump terminó con código $LASTEXITCODE" }
    Write-Output "Respaldo creado: $path"
}
finally { Remove-Item Env:PGPASSWORD -ErrorAction SilentlyContinue }
