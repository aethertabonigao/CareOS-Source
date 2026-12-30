param(
    [string]$JavaHome,
    [string]$ConnectionString = 'postgresql://postgres.fqprxjzlrtupsbflhonk:[YOUR-DATABASE-PASSWORD]@aws-1-ap-northeast-2.pooler.supabase.com:5432/postgres',
    [switch]$SavePassword,
    [switch]$SeedDemo
)

$ErrorActionPreference = 'Stop'
$carePreviousJavaHome = $env:JAVA_HOME
$carePreviousUrl = $env:CAREOS_DB_JDBC_URL
$carePreviousUser = $env:CAREOS_DB_USER
try {
    if ($JavaHome) { $env:JAVA_HOME = $JavaHome }
    if (-not ($env:CAREOS_DB_JDBC_URL -and $env:CAREOS_DB_USER)) {
        if (-not $ConnectionString) {
            Write-Host 'In Supabase, click Connect, select Session pooler, and copy the URI as shown.'
            Write-Host 'Leave the password placeholder in the URI. Enter your database password at the next prompt.'
            $careUri = Read-Host 'Paste the Session pooler URI' -AsSecureString
            $careBuffer = [Runtime.InteropServices.Marshal]::SecureStringToBSTR($careUri)
            try { $ConnectionString = [Runtime.InteropServices.Marshal]::PtrToStringBSTR($careBuffer) }
            finally {
                [Runtime.InteropServices.Marshal]::ZeroFreeBSTR($careBuffer)
                $careUri.Dispose()
            }
        }
        $carePattern = '^postgres(?:ql)?://(?<user>postgres\.fqprxjzlrtupsbflhonk):\[YOUR-DATABASE-PASSWORD\]@(?<host>[a-z0-9-]+\.pooler\.supabase\.com):5432/postgres(?:\?sslmode=(?:require|verify-full))?$'
        if ($ConnectionString.Trim() -notmatch $carePattern) {
            throw 'Copy the Session pooler URI for the CareOS project. It must use port 5432 and contain [YOUR-DATABASE-PASSWORD].'
        }
        $env:CAREOS_DB_JDBC_URL = 'jdbc:postgresql://{0}:5432/postgres' -f $Matches.host
        $env:CAREOS_DB_USER = $Matches.user
        $ConnectionString = $null
    }
    & (Join-Path $PSScriptRoot 'start-service.ps1') -SavePassword:$SavePassword -SeedDemo:$SeedDemo
} finally {
    $env:JAVA_HOME = $carePreviousJavaHome
    $env:CAREOS_DB_JDBC_URL = $carePreviousUrl
    $env:CAREOS_DB_USER = $carePreviousUser
}
