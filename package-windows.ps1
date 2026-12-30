param([string]$Destination = (Join-Path $PSScriptRoot 'target\windows'))
$ErrorActionPreference = 'Stop'
if (-not $env:JAVA_HOME) { throw 'Set JAVA_HOME to a Java 21 JDK before packaging.' }
$jar = Join-Path $PSScriptRoot 'target\careos-0.6.1.jar'
if (-not (Test-Path -LiteralPath $jar)) { throw 'Run mvn verify first.' }
$inputFolder = Join-Path $PSScriptRoot 'target\desktop-package-0.6.1'
New-Item -ItemType Directory -Force -Path $inputFolder,$Destination,(Join-Path $inputFolder 'lib') | Out-Null
Copy-Item -LiteralPath $jar -Destination $inputFolder -Force
Get-ChildItem -LiteralPath (Join-Path $PSScriptRoot 'target\lib') -Filter '*.jar' |
    Where-Object Name -NotMatch '^(postgresql|checker-qual|sqlite|HikariCP|slf4j)' |
    Copy-Item -Destination (Join-Path $inputFolder 'lib') -Force
Copy-Item -LiteralPath (Join-Path $PSScriptRoot 'target\javafx') -Destination $inputFolder -Recurse -Force
$icon = Join-Path $PSScriptRoot 'docs\branding\careos.ico'
$arguments = @('--type','app-image','--name','CareOS','--app-version','0.6.1','--vendor','CareOS',
    '--description','CareOS 0.6 Hospital Information System','--icon',$icon,'--input',$inputFolder,
    '--main-jar','careos-0.6.1.jar','--main-class','com.careos.app.Launcher','--dest',$Destination,
    '--add-modules','java.base,java.desktop,java.net.http,java.logging,java.xml,jdk.unsupported,jdk.crypto.ec',
    '--java-options','--module-path=$APPDIR/javafx','--java-options','--add-modules=javafx.controls',
    '--java-options','-Dcareos.serviceHome=$APPDIR/../../Service')
& (Join-Path $env:JAVA_HOME 'bin\jpackage.exe') @arguments
if ($LASTEXITCODE -ne 0) { throw 'Packaging failed. Check the jpackage output.' }
$service = Join-Path $Destination 'Service'
$serviceRuntime = Join-Path $service 'runtime'
New-Item -ItemType Directory -Force -Path $service,(Join-Path $service 'lib') | Out-Null
Copy-Item -LiteralPath $jar,(Join-Path $PSScriptRoot 'prod-ca-2021.crt') -Destination $service -Force
Get-ChildItem -LiteralPath (Join-Path $PSScriptRoot 'target\lib') -Filter '*.jar' |
    Where-Object Name -NotMatch '^(javafx-|jna)' |
    Copy-Item -Destination (Join-Path $service 'lib') -Force
& (Join-Path $env:JAVA_HOME 'bin\jlink.exe') --add-modules java.desktop,java.net.http,java.sql,java.naming,java.management,jdk.httpserver,jdk.crypto.ec,jdk.unsupported --strip-debug --no-man-pages --no-header-files --compress=zip-6 --output $serviceRuntime
if ($LASTEXITCODE -ne 0) { throw 'The bundled CareOS service runtime could not be built.' }
@'
1. Extract the entire ZIP, keeping the CareOS and Service folders together.
2. Open CareOS\CareOS.exe.
3. Enter your CareOS staff username and password. On first use, also enter
   the Supabase database password in the field below them.
4. Click Sign in. Windows remembers the database password for this account
   after a successful connection.
'@ | Set-Content -LiteralPath (Join-Path $Destination 'START HERE.txt') -Encoding utf8
Write-Output "Portable CareOS bundle created in $Destination. Keep the CareOS and Service folders together."
