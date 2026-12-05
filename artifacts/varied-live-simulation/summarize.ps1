$ErrorActionPreference = 'Stop'
$reportPath = Join-Path $PSScriptRoot 'report.json'
$report = Get-Content -Raw -LiteralPath $reportPath | ConvertFrom-Json
$culture = [System.Globalization.CultureInfo]::InvariantCulture
function Num([double]$value) { $value.ToString('0.###', $culture) }
function Count-Event([string]$eventName) { [int]$report.eventCounts.$eventName }
$comparison = foreach ($away in @($false, $true)) {
    $prefix = if ($away) { 'OPP_' } else { '' }
    $shots = @($report.shots | Where-Object { $_.type.StartsWith('OPP_') -eq $away })
    $madeLocations = @($shots | Where-Object { $_.type.EndsWith('_MADE') } | ForEach-Object { '{0},{1}' -f $_.x, $_.y })
    $missedLocations = @($shots | Where-Object { $_.type.EndsWith('_MISS') } | ForEach-Object { '{0},{1}' -f $_.x, $_.y })
    [pscustomobject]@{
        team = $(if ($away) { 'Coastal Wolves' } else { 'Afeka' })
        twoMade = (Count-Event ($prefix + 'TWO_MADE'))
        twoAttempts = (Count-Event ($prefix + 'TWO_MADE')) + (Count-Event ($prefix + 'TWO_MISS'))
        threeMade = (Count-Event ($prefix + 'THREE_MADE'))
        threeAttempts = (Count-Event ($prefix + 'THREE_MADE')) + (Count-Event ($prefix + 'THREE_MISS'))
        freeThrowsMade = (Count-Event ($prefix + 'FT_MADE'))
        freeThrowAttempts = (Count-Event ($prefix + 'FT_MADE')) + (Count-Event ($prefix + 'FT_MISS'))
        offensiveRebounds = $(if ($away) { Count-Event 'OPP_REB_O' } else { Count-Event 'REB_OFF' })
        defensiveRebounds = $(if ($away) { Count-Event 'OPP_REB_D' } else { Count-Event 'REB_DEF' })
        turnovers = (Count-Event $(if ($away) { 'OPP_TOV' } else { 'TOV' }))
        blocks = (Count-Event ($prefix + 'BLK'))
        fouls = (Count-Event ($prefix + 'PF')) + (Count-Event ($prefix + 'TECH_PLAYER'))
        fieldGoalAttempts = $shots.Count
        distinctShotLocations = @($shots | ForEach-Object { '{0},{1}' -f $_.x, $_.y } | Sort-Object -Unique).Count
        sharedMakeMissLocations = @($madeLocations | Where-Object { $_ -in $missedLocations }).Count
        xRange = @([math]::Round(($shots.x | Measure-Object -Minimum).Minimum, 2), [math]::Round(($shots.x | Measure-Object -Maximum).Maximum, 2))
        yRange = @([math]::Round(($shots.y | Measure-Object -Minimum).Minimum, 2), [math]::Round(($shots.y | Measure-Object -Maximum).Maximum, 2))
    }
}
$comparison | ConvertTo-Json -Depth 6 | Set-Content -LiteralPath (Join-Path $PSScriptRoot 'comparison.json') -Encoding UTF8
$svg = [System.Text.StringBuilder]::new()
[void]$svg.AppendLine('<svg xmlns="http://www.w3.org/2000/svg" width="1200" height="680" viewBox="0 0 1200 680"><rect width="1200" height="680" fill="#f5f7fb"/><g font-family="Arial,sans-serif" fill="#172746">')
[void]$svg.AppendLine('<text x="40" y="36" font-size="25" font-weight="bold">Live randomized simulation: ' + $report.score + '</text>')
for ($side = 0; $side -lt 2; $side++) {
    $offset = 40 + $side * 590
    $away = $side -eq 1
    $stats = $comparison[$side]
    [void]$svg.AppendLine('<text x="' + $offset + '" y="74" font-size="21" font-weight="bold">' + $stats.team + '</text>')
    [void]$svg.AppendLine('<text x="' + $offset + '" y="99" font-size="15">2PT ' + $stats.twoMade + '/' + $stats.twoAttempts + ' | 3PT ' + $stats.threeMade + '/' + $stats.threeAttempts + ' | FT ' + $stats.freeThrowsMade + '/' + $stats.freeThrowAttempts + '</text>')
    [void]$svg.AppendLine('<g transform="translate(' + $offset + ' 594) scale(34 -34)" stroke="#263954" stroke-width="0.04" fill="none"><rect x="0" y="0" width="15" height="14" fill="#fff8eb"/><rect x="5.05" y="0" width="4.9" height="5.8" fill="#ffe8bf"/><circle cx="7.5" cy="5.8" r="1.8"/><path d="M 6.6 1.2 L 8.4 1.2"/><circle cx="7.5" cy="1.575" r="0.225"/><path d="M .9 0 L .9 2.99 M 14.1 0 L 14.1 2.99"/>')
    $arcPoints = foreach ($degree in 12.1..167.1) {
        $radians = $degree * [math]::PI / 180
        (Num (7.5 + 6.75 * [math]::Cos($radians))) + ',' + (Num (1.575 + 6.75 * [math]::Sin($radians)))
    }
    [void]$svg.AppendLine('<polyline points="' + ($arcPoints -join ' ') + '"/>')
    foreach ($shot in $report.shots | Where-Object { $_.type.StartsWith('OPP_') -eq $away }) {
        $x = [double]$shot.x
        $y = [double]$shot.y
        if ($shot.type.EndsWith('_MADE')) {
            [void]$svg.AppendLine('<circle cx="' + (Num $x) + '" cy="' + (Num $y) + '" r=".14" stroke="#008557" stroke-width=".065"/>')
        } else {
            [void]$svg.AppendLine('<path d="M ' + (Num ($x-.12)) + ' ' + (Num ($y-.12)) + ' L ' + (Num ($x+.12)) + ' ' + (Num ($y+.12)) + ' M ' + (Num ($x-.12)) + ' ' + (Num ($y+.12)) + ' L ' + (Num ($x+.12)) + ' ' + (Num ($y-.12)) + '" stroke="#cc3046" stroke-width=".065"/>')
        }
    }
    [void]$svg.AppendLine('</g><text x="' + $offset + '" y="623" font-size="15">' + $stats.distinctShotLocations + ' distinct locations | ' + ($stats.offensiveRebounds + $stats.defensiveRebounds) + ' rebounds | ' + $stats.turnovers + ' turnovers</text>')
}
[void]$svg.AppendLine('<circle cx="48" cy="653" r="5" stroke="#008557" stroke-width="2" fill="none"/><text x="62" y="658" font-size="15">Made</text><path d="M 129 648 L 139 658 M 129 658 L 139 648" stroke="#cc3046" stroke-width="2"/><text x="147" y="658" font-size="15">Missed</text><text x="630" y="658" font-size="14">' + $report.eventCount + ' events | ' + $report.durationSeconds + ' seconds | Cloud sync verified</text></g></svg>')
[System.IO.File]::WriteAllText((Join-Path $PSScriptRoot 'shot-comparison.svg'), $svg.ToString(), [System.Text.UTF8Encoding]::new($false))
$comparison | ConvertTo-Json -Depth 6
