# Prints CLAUDE.md's STATE block, and PROFILE.md's Always block, at session start.
#
# Why this exists: CLAUDE.md is auto-loaded at the start of a session, but a long session
# under context compaction can summarise it away - precisely when a wrong write to memory\
# or a skipped wrap-up is most likely. This hook re-states the cursor on every session start,
# including resume and clear, so the position is never guessed.
#
# PROFILE.md's Always block rides along because it is the one memory content that shapes EVERY
# reply, including the trivial router row, which reads no file at all. D-038.
#
# It prints nothing and exits 0 if anything is missing. A broken hook must never block a session.

$ErrorActionPreference = 'Stop'

# Returns the lines under "## <sigil><Name>" up to the next "## " heading, with HTML comments
# dropped. The pattern avoids putting a non-ASCII character in this script.
function Get-Section {
    param([string] $Path, [string] $Name)

    if (-not (Test-Path -LiteralPath $Path)) { return '' }
    $lines = @(Get-Content -LiteralPath $Path)

    $hit = $lines | Select-String -Pattern ('^##\s+\S*' + $Name + '\s*$') | Select-Object -First 1
    if (-not $hit) { return '' }

    # Select-String's LineNumber is 1-based, so it is already the index of the next line.
    $body = [System.Collections.Generic.List[string]]::new()
    $inComment = $false
    for ($i = $hit.LineNumber; $i -lt $lines.Count; $i++) {
        if ($lines[$i] -match '^##\s') { break }
        if ($inComment) {
            if ($lines[$i] -match '-->') { $inComment = $false }
            continue
        }
        if ($lines[$i] -match '<!--') {
            if ($lines[$i] -notmatch '-->') { $inComment = $true }
            continue
        }
        $body.Add($lines[$i])
    }

    return ($body -join "`n").Trim()
}

try {
    $root = Join-Path $PSScriptRoot '..\..'

    $state = Get-Section (Join-Path $root 'CLAUDE.md') 'STATE'
    if (-not $state) { exit 0 }

    Write-Output 'Weka-GUI memory cursor, re-stated from CLAUDE.md:'
    Write-Output ''
    Write-Output $state
    Write-Output ''

    $always = Get-Section (Join-Path $root 'memory\PROFILE.md') 'Always'
    if ($always) {
        Write-Output 'Who you are writing for, from memory\PROFILE.md (the full file is row-gated):'
        Write-Output ''
        Write-Output $always
        Write-Output ''
    }

    Write-Output 'Classify the request against CLAUDE.md ROUTER and print "row: <name> -> <files>" before your first read.'
}
catch {
    exit 0
}
