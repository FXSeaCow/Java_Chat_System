$ErrorActionPreference = 'Stop'
Push-Location -LiteralPath $PSScriptRoot
try {
$resourcesDir = Join-Path $PSScriptRoot 'user-client\src\main\resources'
& mvn -q -pl user-client -am package '-DskipTests'
if ($LASTEXITCODE -ne 0) { throw 'Client build failed.' }
& java -cp "user-client/target/classes;common/target/classes;user-client/target/dependency/*;$resourcesDir" com.javachat.user.UserClientApp
if ($LASTEXITCODE -ne 0) { throw 'Client exited with an error.' }
} finally {
    Pop-Location
}
