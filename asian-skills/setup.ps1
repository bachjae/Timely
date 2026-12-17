# One-time machine setup for asian-skills.
#   powershell -ExecutionPolicy Bypass -File setup.ps1
# Installs the global instructions in config/, adds the marketplaces, and turns on
# asian-core for your user so every repo has them.
# Per repo, run /housewarming inside Claude to add asian-web, asian-app or asian-content.

# 'Continue', not 'Stop': on Windows PowerShell 5.1, 'Stop' turns any stderr from
# gh or claude into a fatal error, even on success. Failures are checked explicitly.
$ErrorActionPreference = 'Continue'
$here = Split-Path -Parent $MyInvocation.MyCommand.Path
$claudeDir = if ($env:CLAUDE_CONFIG_DIR) { $env:CLAUDE_CONFIG_DIR } else { Join-Path $HOME '.claude' }

function Test-Tool($name) { $null -ne (Get-Command $name -ErrorAction SilentlyContinue) }

if (-not (Test-Tool 'claude')) { throw 'Claude Code (claude) is not on PATH. Install it first.' }

# 1. Global instructions. An existing file that differs is kept as <name>.bak.
New-Item -ItemType Directory -Force $claudeDir | Out-Null
foreach ($file in 'CLAUDE.md', 'RTK.md') {
    $src = Join-Path $here "config\$file"
    $dst = Join-Path $claudeDir $file
    if ((Test-Path $dst) -and ((Get-FileHash $dst).Hash -ne (Get-FileHash $src).Hash)) {
        Copy-Item $dst "$dst.bak" -Force -ErrorAction Stop
        Write-Host "Backed up $dst to $dst.bak"
    }
    Copy-Item $src $dst -Force -ErrorAction Stop
    Write-Host "Installed $file"
}

# 2. Marketplaces. Adding one that already exists is not an error worth stopping for.
$marketplaces = 'bachjae/asian-skills'
foreach ($m in $marketplaces) {
    claude plugin marketplace add $m --scope user
    if ($LASTEXITCODE -ne 0) { Write-Host "Marketplace $m was not added (it may already be there)." }
}

# 3. Plugins every repo gets.
$plugins = 'asian-core@asian-skills'
foreach ($p in $plugins) {
    claude plugin install $p --scope user
    if ($LASTEXITCODE -ne 0) { Write-Host "Plugin $p was not installed (it may already be there)." }
}

# 4. rtk: the program plus its PreToolUse hook, which rewrites shell commands through rtk.
#    RTK.md in config/ only tells Claude about it; the hook does the rewriting.
if (Test-Tool 'rtk') {
    rtk init -g --hook-only --auto-patch
    if ($LASTEXITCODE -ne 0) { Write-Host 'rtk hook install failed; run "rtk init -g" by hand.' }
} else {
    Write-Host 'rtk (Rust Token Killer) is not installed: https://github.com/rtk-ai/rtk'
    Write-Host 'Install it, then run: rtk init -g --hook-only --auto-patch'
}

# 5. yt-dlp lets tv-for-homework analyze video URLs (local files work without it).
if (-not (Test-Tool 'yt-dlp') -and (Test-Tool 'winget')) {
    winget install --id yt-dlp.yt-dlp -e --accept-source-agreements --accept-package-agreements
}

Write-Host ''
Write-Host 'Done. In each repo, open Claude and run /housewarming to add the bundles that repo needs.'
