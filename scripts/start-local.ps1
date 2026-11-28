param(
    [Alias('Profile')]
    [ValidateSet('local', 'neon')]
    [string]$RunProfile = 'local'
)

$ErrorActionPreference = 'Stop'

try {
    $repoRoot = Split-Path -Parent $PSScriptRoot
    Set-Location -LiteralPath $repoRoot

    if ($RunProfile -eq 'neon') {
        $allowedKeys = @('NEON_JDBC_URL', 'NEON_DB_USERNAME', 'NEON_DB_PASSWORD', 'JWT_SECRET')
        $configPath = Join-Path $repoRoot '.env.neon'
        if (Test-Path -LiteralPath $configPath) {
            $lineNumber = 0
            foreach ($configLine in (Get-Content -LiteralPath $configPath -Encoding UTF8)) {
                $lineNumber++
                $line = $configLine.Trim()
                if (!$line -or $line.StartsWith('#')) { continue }
                if ($line -notmatch '^([A-Za-z_][A-Za-z0-9_]*)\s*=\s*(.*)$') {
                    throw "Invalid .env.neon syntax at line $lineNumber. Use KEY=VALUE."
                }
                $key = $Matches[1]
                $value = $Matches[2].Trim()
                if ($allowedKeys -cnotcontains $key) {
                    throw "Unsupported .env.neon key at line $lineNumber. Allowed keys: $($allowedKeys -join ', ')."
                }
                if ($value.StartsWith('"') -or $value.StartsWith("'")) {
                    if ($value.Length -lt 2 -or $value[$value.Length - 1] -ne $value[0]) {
                        throw "Unclosed quoted value in .env.neon at line $lineNumber."
                    }
                    $value = $value.Substring(1, $value.Length - 2)
                }
                # Treat values as literal text. Never execute, expand or print secrets.
                if ([string]::IsNullOrEmpty([Environment]::GetEnvironmentVariable($key, 'Process'))) {
                    [Environment]::SetEnvironmentVariable($key, $value, 'Process')
                }
            }
        }

        foreach ($requiredKey in @('NEON_JDBC_URL', 'NEON_DB_USERNAME', 'NEON_DB_PASSWORD')) {
            if ([string]::IsNullOrWhiteSpace([Environment]::GetEnvironmentVariable($requiredKey, 'Process'))) {
                throw "Missing $requiredKey. Copy .env.neon.example to .env.neon and fill in your Neon connection settings, or set these environment variables. See README.md for setup."
            }
        }
        if (!$env:NEON_JDBC_URL.StartsWith('jdbc:postgresql://')) {
            throw 'NEON_JDBC_URL must start with jdbc:postgresql://. Put the username and password in their separate settings.'
        }
        try {
            $connectionUri = [Uri]($env:NEON_JDBC_URL.Substring(5))
            if (!$connectionUri.IsAbsoluteUri -or !$connectionUri.Host -or $connectionUri.UserInfo) {
                throw 'Invalid JDBC connection address'
            }
            $query = New-Object 'System.Collections.Generic.Dictionary[string,string]' ([StringComparer]::Ordinal)
            foreach ($queryPair in $connectionUri.Query.TrimStart('?').Split('&')) {
                $queryParts = $queryPair -split '=', 2
                if ($queryParts.Length -eq 2) {
                    $queryKey = [Uri]::UnescapeDataString($queryParts[0])
                    if ($query.ContainsKey($queryKey)) { throw 'Duplicate connection parameter' }
                    $query.Add($queryKey, [Uri]::UnescapeDataString($queryParts[1]))
                }
            }
        } catch {
            throw 'Invalid NEON_JDBC_URL. Use the JDBC URL format in .env.neon.example, without embedded credentials.'
        }
        if ($query.ContainsKey('user') -or $query.ContainsKey('password')) {
            throw 'Keep database credentials out of NEON_JDBC_URL. Use NEON_DB_USERNAME and NEON_DB_PASSWORD.'
        }
        if ($query['sslmode'] -cnotin @('require', 'verify-full')) {
            throw 'NEON_JDBC_URL must include sslmode=verify-full (recommended) or sslmode=require.'
        }
        if ([string]::IsNullOrWhiteSpace($env:JWT_SECRET)) {
            $keyBytes = New-Object byte[] 64
            $random = [System.Security.Cryptography.RandomNumberGenerator]::Create()
            try { $random.GetBytes($keyBytes) } finally { $random.Dispose() }
            $env:JWT_SECRET = [Convert]::ToBase64String($keyBytes)
            Write-Host 'Using a temporary JWT key. Set JWT_SECRET in .env.neon to keep logins valid across restarts.'
        }
    }

    $jdkCandidates = @($env:JAVA_HOME)
    $jdkCandidates += @(Get-Command java.exe -CommandType Application -All -ErrorAction SilentlyContinue |
        ForEach-Object { Split-Path -Parent (Split-Path -Parent $_.Source) })
    foreach ($jdkDirectory in @("$env:USERPROFILE\.jdks", "$env:ProgramFiles\Eclipse Adoptium")) {
        $jdkCandidates += @(Get-ChildItem -LiteralPath $jdkDirectory -Directory -ErrorAction SilentlyContinue |
            Select-Object -ExpandProperty FullName)
    }

    $selectedJdk = $null
    foreach ($jdkCandidate in ($jdkCandidates | Where-Object { $_ } | Select-Object -Unique)) {
        $jdkCandidate = $jdkCandidate.Trim('"')
        $compilerPath = Join-Path $jdkCandidate 'bin\javac.exe'
        if (!(Test-Path -LiteralPath $compilerPath) -or
            !(Test-Path -LiteralPath (Join-Path $jdkCandidate 'bin\java.exe'))) {
            continue
        }
        try {
            $compilerVersion = (& $compilerPath -version 2>&1 | Out-String).Trim()
            if ($LASTEXITCODE -eq 0 -and $compilerVersion -match '(?m)^javac\s+(\d+)(?:[.\s-]|$)' -and
                [int]$Matches[1] -ge 21) {
                $selectedJdk = $jdkCandidate
                break
            }
        } catch {
            continue
        }
    }

    if (!$selectedJdk) {
        throw 'JDK 21 or newer was not found. Install a JDK and set JAVA_HOME to its installation directory.'
    }

    $env:JAVA_HOME = $selectedJdk
    $env:PATH = "$selectedJdk\bin;$env:PATH"
    Write-Host "Starting $RunProfile server with JDK: $selectedJdk"
    $mavenArguments = @("-Dspring-boot.run.profiles=$RunProfile", 'spring-boot:run')
    if ($RunProfile -eq 'local') { $mavenArguments = @('-Plocal') + $mavenArguments }
    & (Join-Path $repoRoot 'mvnw.cmd') @mavenArguments @args
    exit $LASTEXITCODE
} catch {
    [Console]::Error.WriteLine("Startup failed: $($_.Exception.Message)")
    exit 1
}
