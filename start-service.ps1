param([switch]$SavePassword,[switch]$SeedDemo)

$ErrorActionPreference = 'Stop'
if ($SavePassword -and $SeedDemo) { throw 'Choose either password setup or demo data import.' }

function Test-CareOsReady([string]$BaseUrl) {
    Add-Type -AssemblyName System.Net.Http
    $careHandler = [Net.Http.HttpClientHandler]::new()
    $careHandler.UseProxy = $false
    $careHandler.AllowAutoRedirect = $false
    $careClient = [Net.Http.HttpClient]::new($careHandler)
    $careClient.Timeout = [TimeSpan]::FromSeconds(2)
    try {
        $careHealth = $careClient.GetAsync("$BaseUrl/health").GetAwaiter().GetResult()
        try {
            if ([int]$careHealth.StatusCode -ne 200) { return $false }
            $careData = $careHealth.Content.ReadAsStringAsync().GetAwaiter().GetResult() | ConvertFrom-Json
            if ($careData.data -ne 'ready') { return $false }
        } finally { $careHealth.Dispose() }
        $careRoute = $careClient.GetAsync("$BaseUrl/v1/workspace/Accounts/login/2").GetAwaiter().GetResult()
        try {
            if ([int]$careRoute.StatusCode -ne 405) { return $false }
            $careDetail = $careRoute.Content.ReadAsStringAsync().GetAwaiter().GetResult() | ConvertFrom-Json
            return ($careDetail.error -eq 'Use the CareOS desktop app to access this operation.')
        } finally { $careRoute.Dispose() }
    } catch { return $false }
    finally { $careClient.Dispose() }
}

function Test-CareOsPort([string]$HostAddress, [int]$Port) {
    $careTcp = [Net.Sockets.TcpClient]::new()
    try {
        $careConnect = $careTcp.ConnectAsync($HostAddress, $Port)
        return ($careConnect.Wait(500) -and $careTcp.Connected)
    } catch { return $false }
    finally { $careTcp.Dispose() }
}

function Get-CareOsCredentialPath {
    $careLocal = [Environment]::GetFolderPath('LocalApplicationData')
    if (-not $careLocal) { throw 'Windows could not locate this account''s application data folder.' }
    $careHasher = [Security.Cryptography.SHA256]::Create()
    try {
        $careIdentity = [Text.Encoding]::UTF8.GetBytes("$($env:CAREOS_DB_JDBC_URL)|$($env:CAREOS_DB_USER)")
        $careName = [BitConverter]::ToString($careHasher.ComputeHash($careIdentity)).Replace('-', '')
    } finally { $careHasher.Dispose() }
    return Join-Path $careLocal "CareOS\Credentials\$careName.dpapi"
}

function Write-CareOsCredential([string]$CredentialPath, [securestring]$Password) {
    if ($Password.Length -eq 0) { throw 'Enter a Supabase database password.' }
    $careEncrypted = ConvertFrom-SecureString -SecureString $Password
    $careParent = Split-Path -Parent $CredentialPath
    [void][IO.Directory]::CreateDirectory($careParent)
    $careTemp = Join-Path $careParent ([Guid]::NewGuid().ToString('N') + '.tmp')
    try {
        [IO.File]::WriteAllText($careTemp, $careEncrypted, [Text.Encoding]::ASCII)
        Move-Item -LiteralPath $careTemp -Destination $CredentialPath -Force
    } finally {
        if (Test-Path -LiteralPath $careTemp) { Remove-Item -LiteralPath $careTemp -ErrorAction SilentlyContinue }
    }
}

$carePort = if ($env:PORT) { [int]$env:PORT } else { 8080 }
$careHttpHost = if ($env:CAREOS_BIND -and $env:CAREOS_BIND -notin @('0.0.0.0','::')) { $env:CAREOS_BIND } else { '127.0.0.1' }
$careBaseUrl = [UriBuilder]::new('http', $careHttpHost, $carePort).Uri.AbsoluteUri.TrimEnd('/')
$carePreviousPassword = $env:CAREOS_DB_PASSWORD
$carePreviousRoot = $env:CAREOS_DB_SSL_ROOT_CERT
$careStoredPassword = $null
$careLocked = $false
$careMutex = [Threading.Mutex]::new($false, "Local\CareOS.Service.$carePort")
try {
    if (-not $SavePassword -and -not $SeedDemo) {
        for ($careAttempt = 0; $careAttempt -lt 20; $careAttempt++) {
            if (Test-CareOsReady $careBaseUrl) {
                Write-Host "CareOS is already running on port $carePort. Open the desktop app and sign in."
                return
            }
            try { $careLocked = $careMutex.WaitOne(500) }
            catch [Threading.AbandonedMutexException] { $careLocked = $true }
            if ($careLocked) { break }
        }
        if (-not $careLocked) { throw 'Another CareOS launcher is starting the service. Wait for it to report that CareOS is listening.' }
        if (Test-CareOsPort $careHttpHost $carePort) {
            if (Test-CareOsReady $careBaseUrl) {
                Write-Host "CareOS is already running on port $carePort. Open the desktop app and sign in."
                return
            }
            throw "Port $carePort is occupied by a service that did not respond as CareOS."
        }
    }

    if (-not $env:CAREOS_DB_JDBC_URL) { $env:CAREOS_DB_JDBC_URL = Read-Host 'Supabase session pooler JDBC URL' }
    if (-not $env:CAREOS_DB_USER) { $env:CAREOS_DB_USER = Read-Host 'Supabase session pooler database username' }

    if ($SavePassword -or -not $env:CAREOS_DB_PASSWORD) {
        $careCredentialPath = Get-CareOsCredentialPath
        if (-not $SavePassword -and (Test-Path -LiteralPath $careCredentialPath)) {
            try {
                $careEncrypted = [IO.File]::ReadAllText($careCredentialPath)
                $careStoredPassword = ConvertTo-SecureString -String $careEncrypted -ErrorAction Stop
                if ($careStoredPassword.Length -eq 0) { throw 'The saved password was empty.' }
            } catch {
                if ($careStoredPassword) { $careStoredPassword.Dispose() }
                $careStoredPassword = $null
                Write-Warning 'Windows could not open the saved CareOS password. Enter it again to update it.'
            }
        }

        if ($SavePassword -and $env:CAREOS_DB_PASSWORD) {
            $careStoredPassword = ConvertTo-SecureString -String $env:CAREOS_DB_PASSWORD -AsPlainText -Force
        } elseif (-not $careStoredPassword) {
            $careStoredPassword = Read-Host 'Supabase database password' -AsSecureString
            Write-CareOsCredential $careCredentialPath $careStoredPassword
        }
        if ($SavePassword) {
            if ($env:CAREOS_DB_PASSWORD) { Write-CareOsCredential $careCredentialPath $careStoredPassword }
            Write-Host 'Saved the database password for this Windows account.'
            return
        }
    }

    $careOsSupabaseRoot = Join-Path $PSScriptRoot 'prod-ca-2021.crt'
    if (-not $carePreviousRoot -and (Test-Path -LiteralPath $careOsSupabaseRoot)) {
        $env:CAREOS_DB_SSL_ROOT_CERT = $careOsSupabaseRoot
    }
    $careOsJar = Join-Path $PSScriptRoot 'careos-0.6.1.jar'
    if (-not (Test-Path -LiteralPath $careOsJar)) {
        $careOsJar = Join-Path $PSScriptRoot 'target\careos-0.6.1.jar'
    }
    if (-not (Test-Path -LiteralPath $careOsJar)) { throw 'Build with mvn verify, or extract the Windows bundle.' }
    $careOsDependencies = Join-Path (Split-Path -Parent $careOsJar) 'lib\*'
    $careOsBundledJava = Join-Path $PSScriptRoot 'runtime\bin\java.exe'
    $careOsJava = if (Test-Path -LiteralPath $careOsBundledJava) { $careOsBundledJava }
        elseif ($env:JAVA_HOME) { Join-Path $env:JAVA_HOME 'bin\java.exe' }
        else { 'java.exe' }
    if ($careStoredPassword) {
        $carePointer = [Runtime.InteropServices.Marshal]::SecureStringToBSTR($careStoredPassword)
        try { $env:CAREOS_DB_PASSWORD = [Runtime.InteropServices.Marshal]::PtrToStringBSTR($carePointer) }
        finally { [Runtime.InteropServices.Marshal]::ZeroFreeBSTR($carePointer) }
    }
    if ($SeedDemo) {
        & $careOsJava -cp "$careOsJar;$careOsDependencies" com.careos.remote.WorkspaceServer --seed-demo
    } else {
        Write-Host 'Keep this window open while using CareOS. Sign in after the service reports that it is listening.'
        & $careOsJava -cp "$careOsJar;$careOsDependencies" com.careos.remote.WorkspaceServer
    }
    if ($LASTEXITCODE -ne 0) {
        throw "CareOS service exited with code $LASTEXITCODE. If the database password changed, run Update Saved Password.cmd."
    }
} finally {
    $env:CAREOS_DB_SSL_ROOT_CERT = $carePreviousRoot
    $env:CAREOS_DB_PASSWORD = $carePreviousPassword
    if ($careStoredPassword) { $careStoredPassword.Dispose() }
    if ($careLocked) { $careMutex.ReleaseMutex() }
    $careMutex.Dispose()
}
