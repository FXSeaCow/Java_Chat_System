$ErrorActionPreference = 'Stop'
Push-Location -LiteralPath $PSScriptRoot
try {
    & mvn -q -pl server -am package '-DskipTests'
    if ($LASTEXITCODE -ne 0) { throw 'Server build failed.' }
    & java -jar 'server/target/server-1.0-SNAPSHOT-exec.jar'
    if ($LASTEXITCODE -ne 0) { throw 'Server exited with an error.' }
} finally {
    Pop-Location
}
