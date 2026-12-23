# Run in PowerShell on x64 Windows with the Rust MSVC toolchain.
$ErrorActionPreference = 'Stop'
$root = (Resolve-Path "$PSScriptRoot\..\..").Path
$target = Join-Path $root 'target'
$out = Join-Path $target 'webvpn-win-x64'
$version = '1.0.4258.31'
$package = Join-Path $target "webview2-$version.zip"
$sdk = Join-Path $target "webview2-$version"
$sha256 = '56f7f4b8bf9aee4b8efefbbdd4f67d5f74ebd1b100ed0806da71bf76af481aa9'
New-Item -ItemType Directory -Path $out -Force | Out-Null
Push-Location $root
try {
    cargo build --locked --release -p lnu-elytra-examples --bin csvpn-desktop --target-dir $target
    if ($LASTEXITCODE -ne 0) { throw 'Rust build failed' }

    if (!(Test-Path -LiteralPath $package)) {
        $url = "https://api.nuget.org/v3-flatcontainer/microsoft.web.webview2/$version/microsoft.web.webview2.$version.nupkg"
        Invoke-WebRequest -UseBasicParsing -Uri $url -OutFile $package
    }
    if ((Get-FileHash -Algorithm SHA256 -LiteralPath $package).Hash -ne $sha256) {
        throw "WebView2 SDK checksum mismatch: $package"
    }
    Expand-Archive -LiteralPath $package -DestinationPath $sdk -Force
    $lib = Join-Path $sdk 'lib\net462'
    $csc = Join-Path $env:WINDIR 'Microsoft.NET\Framework64\v4.0.30319\csc.exe'
    & $csc /nologo /platform:x64 /target:winexe /optimize+ /codepage:65001 "/out:$out\lnuElytra.exe" '/r:System.Web.Extensions.dll' "/r:$lib\Microsoft.Web.WebView2.Core.dll" "/r:$lib\Microsoft.Web.WebView2.WinForms.dll" "$PSScriptRoot\WebVpn.cs"
    if ($LASTEXITCODE -ne 0) { throw 'Windows UI build failed' }

    Copy-Item "$lib\Microsoft.Web.WebView2.Core.dll", "$lib\Microsoft.Web.WebView2.WinForms.dll",
        "$sdk\runtimes\win-x64\native\WebView2Loader.dll", "$target\release\csvpn-desktop.exe",
        "$root\LICENSE", "$PSScriptRoot\README.md" -Destination $out -Force
    Copy-Item "$sdk\LICENSE.txt" "$out\WebView2-LICENSE.txt" -Force
    Copy-Item "$sdk\NOTICE.txt" "$out\WebView2-NOTICE.txt" -Force
    Write-Host "Built $out\lnuElytra.exe"
} finally {
    Pop-Location
}
