param(
  [Parameter(Mandatory = $true)]
  [string]$Version,
  [ValidatePattern('^[0-9a-fA-F]{40}$')]
  [string]$SigningCertificateThumbprint,
  [string]$TimestampUrl
)

$ErrorActionPreference = "Stop"
if ([bool]$SigningCertificateThumbprint -ne [bool]$TimestampUrl) {
  throw 'Provide both the code-signing certificate thumbprint and the RFC 3161 timestamp URL.'
}

function Normalize-AppVersion {
  param(
    [Parameter(Mandatory = $true)]
    [string]$InputVersion
  )

  $prefix = ""
  $body = $InputVersion

  if ($body.StartsWith("v")) {
    $prefix = "v"
    $body = $body.Substring(1)
  }

  if ($body -match '^([0-9]+(\.[0-9]+){1,3})-([0-9]{8})-([0-9]+)$') {
    return "${prefix}$($Matches[1])-$($Matches[4])-$($Matches[3])"
  }

  return $InputVersion
}

function Convert-To-WindowsVersion {
  param(
    [Parameter(Mandatory = $true)]
    [string]$InputVersion
  )

  $body = $InputVersion -replace '^v', ''
  $baseMatch = [regex]::Match($body, '^[0-9]+(?:\.[0-9]+){0,3}')
  if (!$baseMatch.Success) {
    return "0.0.0.0"
  }

  $parts = [System.Collections.Generic.List[int]]::new()
  foreach ($part in $baseMatch.Value.Split('.')) {
    $value = [int]$part
    if ($value -gt 65535) {
      $value = 0
    }
    $parts.Add($value)
  }
  while ($parts.Count -lt 4) {
    $parts.Add(0)
  }

  return ($parts -join '.')
}

$normalizedVersion = Normalize-AppVersion -InputVersion $Version
$windowsVersion = Convert-To-WindowsVersion -InputVersion $normalizedVersion
$scriptDir = Split-Path -Parent $MyInvocation.MyCommand.Path
$nsisArgs = @("/DVERSION=$normalizedVersion", "/DVERSION_NUMERIC=$windowsVersion")
$stagedInstaller = $null

function Sign-NexViewFile([string]$Path) {
  & $signTool sign @storeArgs /sha1 $SigningCertificateThumbprint /fd SHA256 /tr $TimestampUrl /td SHA256 $Path
  if ($LASTEXITCODE -ne 0) { throw "SignTool could not sign and timestamp $Path" }
  & $signTool verify /pa /tw $Path
  if ($LASTEXITCODE -ne 0) { throw "SignTool could not verify $Path" }
  $signature = Get-AuthenticodeSignature -LiteralPath $Path
  if ($signature.Status -ne 'Valid' -or
      $signature.SignerCertificate.Thumbprint -ne $SigningCertificateThumbprint -or
      !$signature.TimeStamperCertificate) {
    throw "Unexpected signer or missing timestamp on $Path"
  }
}

if ($SigningCertificateThumbprint) {
  # The URL also passes through the NSIS command processor.
  $timestampUri = $null
  if ($TimestampUrl -notmatch '^https?://[A-Za-z0-9._:/-]+$' -or
      ![uri]::TryCreate($TimestampUrl, [UriKind]::Absolute, [ref]$timestampUri) -or
      !$timestampUri.Host) {
    throw 'Use an absolute HTTP or HTTPS RFC 3161 timestamp URL.'
  }
  $signTool = Get-Command signtool.exe -CommandType Application -ErrorAction SilentlyContinue |
    Select-Object -First 1 -ExpandProperty Source
  if (!$signTool) {
    $sdk = Join-Path ([Environment]::GetFolderPath('ProgramFilesX86')) 'Windows Kits\10\bin'
    $signTool = Get-ChildItem -Path "$sdk\*\x64\signtool.exe" -ErrorAction SilentlyContinue |
      Sort-Object { [version]$_.Directory.Parent.Name } -Descending |
      Select-Object -First 1 -ExpandProperty FullName
  }
  if (!$signTool -or $signTool -match '[%"$!\x60''\r\n]') { throw 'A usable Windows SDK SignTool is required.' }
  $storeArgs = @()
  $now = Get-Date
  foreach ($scope in 'CurrentUser', 'LocalMachine') {
    $cert = Get-Item -LiteralPath "Cert:\$scope\My\$SigningCertificateThumbprint" -ErrorAction SilentlyContinue
    if ($cert -and $cert.HasPrivateKey -and $cert.NotBefore -le $now -and $cert.NotAfter -gt $now -and
        $cert.EnhancedKeyUsageList.ObjectId.Value -contains '1.3.6.1.5.5.7.3.3') {
      if ($scope -eq 'LocalMachine') { $storeArgs = @('/sm') }
      break
    }
    $cert = $null
  }
  if (!$cert) { throw 'The requested code-signing certificate and private key are unavailable.' }
  $bin = Join-Path $scriptDir '..\..\..\..\build\windows\x64\release'
  $appFiles = 'NexView.exe', 'NexViewService.exe', 'NexViewUpdater.exe',
    'NexViewSessionHelper.exe', 'NexViewPrivacyCursor.exe', 'NexViewPrivacyWindow.dll', 'wgc_plugin.dll'
  $paths = foreach ($name in $appFiles) {
    (Get-Item -LiteralPath (Join-Path $bin $name)).FullName
  }
  foreach ($path in $paths) { Sign-NexViewFile $path }
  $stagedName = "nexview-signing-$([Guid]::NewGuid().ToString('N')).exe"
  $stagedInstaller = Join-Path $scriptDir $stagedName
  $nsisArgs += "/DNEXVIEW_SIGNTOOL=$signTool", "/DNEXVIEW_SIGNER=$SigningCertificateThumbprint",
    "/DNEXVIEW_TIMESTAMP=$TimestampUrl", "/DNEXVIEW_CERT_STORE=$($storeArgs -join ' ')",
    "/DNEXVIEW_STAGED_OUTPUT=$stagedName"
} else {
  Write-Warning 'Building an unsigned NexView installer. Supply a code-signing certificate and timestamp URL for distribution.'
}

Push-Location $scriptDir
try {
  & makensis @nsisArgs "nsis_script.nsi"
  if ($LASTEXITCODE -ne 0) {
    exit $LASTEXITCODE
  }
  if ($stagedInstaller) {
    Sign-NexViewFile $stagedInstaller
    Move-Item -LiteralPath $stagedInstaller -Destination "nexview-win-x64-$normalizedVersion.exe" -Force
  }
} finally {
  Pop-Location
  if ($stagedInstaller -and (Test-Path -LiteralPath $stagedInstaller)) {
    Remove-Item -LiteralPath $stagedInstaller
  }
}
