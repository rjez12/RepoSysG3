param(
    [Parameter(Mandatory=$true)][string]$Backup,
    [string]$Database = 'reposys',
    [string]$User = $(if ($env:REPOSYS_DB_USER) { $env:REPOSYS_DB_USER } else { 'reposys_app' }),
    [string]$HostName = 'localhost',
    [int]$Port = 5432
)
$ErrorActionPreference = 'Stop'
if ([string]::IsNullOrWhiteSpace($env:REPOSYS_DB_PASSWORD)) {
    throw 'Defina REPOSYS_DB_PASSWORD en el entorno antes de restaurar.'
}
if (-not (Test-Path -LiteralPath $Backup -PathType Leaf)) { throw "No existe el archivo: $Backup" }
$env:PGPASSWORD = $env:REPOSYS_DB_PASSWORD
try {
    & pg_restore --host $HostName --port $Port --username $User --dbname $Database --no-owner --no-privileges $Backup
    if ($LASTEXITCODE -ne 0) { throw "pg_restore terminó con código $LASTEXITCODE" }
}
finally { Remove-Item Env:PGPASSWORD -ErrorAction SilentlyContinue }
