# Exports this session's builds as QuickCreate blueprints: vanilla function files whose coordinates are relative (~),
# so `execute positioned <origin> run function quickcreate:build/<name>` builds one anywhere. A blueprint's header says
# how far ahead of a player to put it and where its middle is; QuickCreate reads that, and vanilla ignores comments.
param([string]$Out = (Join-Path $PSScriptRoot '..\..\resources\data\quickcreate\function\build'))
$ErrorActionPreference = 'Stop'
$here = $PSScriptRoot
New-Item -ItemType Directory -Force $Out | Out-Null
$utf8 = New-Object Text.UTF8Encoding $false

# Runs a builder script with relative coordinates and returns its commands.
function Export($script, [string[]]$patches = @()) {
  $src = [IO.File]::ReadAllText((Join-Path $here $script))
  $src = [regex]::Replace($src, 'function A\(\[int\]\$x, \[int\]\$y, \[int\]\$z\) \{[^\n]*\}', 'function A([int]$x, [int]$y, [int]$z) { "~$x ~$y ~$z" }')
  $src = [regex]::Replace($src, '(?m)^if \(\$DryRun\).*$', 'return $cmds')
  for ($i = 0; $i -lt $patches.Count; $i += 2) { $src = $src.Replace($patches[$i], $patches[$i + 1]) }
  $tmp = Join-Path $here "_export_$script"
  [IO.File]::WriteAllText($tmp, $src)
  try { @(& $tmp -OX 0 -OY 0 -OZ 0 | ForEach-Object { $_ -replace '^execute in minecraft:overworld run ', '' }) } finally { Remove-Item $tmp }
}
function Write-Blueprint($name, $header, $lines, [int[]]$bounds) {
  # Load the ground it builds on first, wait for it, and let it go after.
  $area = "~$($bounds[0]) ~$($bounds[1]) ~$($bounds[2]) ~$($bounds[3])"
  $all = @($header) + @("forceload add $area", '# wait 40') + $lines + @("forceload remove $area")
  [IO.File]::WriteAllText((Join-Path $Out "$name.mcfunction"), ($all -join "`n") + "`n", $utf8)
  "$name : $($lines.Count) commands"
}
$names = @('Pinky', 'Cocoa', 'Goldie', 'Sky', 'Blueberry')
function Axolotls($x0, $y, $z0, $tag) {
  $inv = [Globalization.CultureInfo]::InvariantCulture
  for ($v = 0; $v -le 4; $v++) { foreach ($k in 0, 1) {
    [string]::Format($inv, 'summon minecraft:axolotl ~{0} ~{1} ~{2} {{Variant:{3},PersistenceRequired:1b,Invulnerable:1b,FromBucket:1b,CustomName:"{4}",Tags:["{5}"]}}', ($x0 + $v * 1.6), $y, ($z0 + $k * 8 + $v), $v, $names[$v], $tag)
  } }
}

# The palace: the building, its mosaic floors, the gap between its front doors closed, and its aquarium's axolotls.
$palace = (Export 'palace.ps1') + (Export 'floors.ps1' @('$p = "$($OX + $x) $($OY + $y) $($OZ + $z)"', '$p = "~$x ~$y ~$z"')) + @('fill ~22 ~1 ~28 ~22 ~2 ~28 minecraft:quartz_pillar') + (Axolotls 35.5 9 6.5 'qc_palace')
Write-Blueprint 'palace' @('# QuickCreate blueprint: the palace. 45 x 29, three storeys, a dome and four towers, with gardens.', '# ahead 52', '# centre 22 14') $palace @(-12, -10, 56, 50)

# The cherry house: the pink house in cherry wood and blossom, with its axolotls and two cherry trees.
$cherry = Export 'pinkhouse.ps1' @(
  '$x = $OX + 6.5 + ($v % 3); $z = $OZ + 5.5 + $k * 2 + ($v -band 1)', '$x = 6.5 + ($v % 3); $z = 5.5 + $k * 2 + ($v -band 1)',
  'summon minecraft:axolotl $x $($OY + 1.1) $z', 'summon minecraft:axolotl ~$x ~1.1 ~$z',
  'Tags:[`"pinkhouse`"]', 'Tags:[`"qc_cherry_house`"]')
$cherry = $cherry | ForEach-Object {
  $_ -replace 'minecraft:pink_concrete(?![_\w])', 'minecraft:cherry_planks' `
     -replace 'minecraft:magenta_concrete', 'minecraft:cherry_leaves[persistent=true]' `
     -replace 'minecraft:pink_terracotta', 'minecraft:stripped_cherry_wood' `
     -replace 'minecraft:white_concrete', 'minecraft:stripped_cherry_wood'
}
$cherry = @($cherry) + @('place feature minecraft:cherry ~-6 ~0 ~-2', 'place feature minecraft:cherry ~22 ~0 ~12')
Write-Blueprint 'cherry_house' @('# QuickCreate blueprint: the cherry house. Cherry walls, a spiky blossom roof, a chimney, a library and axolotls.', '# ahead 22', '# centre 7 5') $cherry @(-8, -12, 24, 20)

# The mansion: the first one, quartz and gold, with a pool and a rooftop hot tub.
$mansion = Export 'mansion.ps1' @("'minecraft:chain'", "'minecraft:iron_chain'")
Write-Blueprint 'mansion' @('# QuickCreate blueprint: the mansion. Quartz and gold, two storeys, a pool and a rooftop hot tub.', '# ahead 30', '# centre 10 7') $mansion @(-12, -6, 28, 28)
