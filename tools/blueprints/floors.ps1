# Mosaic floors for the palace. Glazed terracotta turned four ways round each 2x2 cell makes a pinwheel; alternating two
# glazes cell by cell makes the mosaic. Only plain floor is replaced, so lights set into the floors and anything standing
# on them stay.
param([int]$OX = -722, [int]$OY = 70, [int]$OZ = 2, [switch]$DryRun)
$ErrorActionPreference = 'Stop'
# Builds straight into a running server through GraftKit's cli (GRAFTKIT_CLI: the path to its src/cli.ts).
$cli = $env:GRAFTKIT_CLI
$cmds = New-Object System.Collections.Generic.List[string]
$PLAIN = 'minecraft:smooth_quartz'
function Tile($x, $y, $z, $block, $only = $PLAIN) {
  $p = "$($OX + $x) $($OY + $y) $($OZ + $z)"
  $cmds.Add("execute in minecraft:overworld run fill $p $p $block replace $only")
}
# The four turns of a 2x2 cell, so each cell's tiles spin round its middle.
function Turn($x, $z) { @('east', 'south', 'north', 'west')[(($x % 2) + 2 * ($z % 2))] }

# A bordered mosaic: two glazes alternating cell by cell, each cell a pinwheel.
function Mosaic($x1, $z1, $x2, $z2, $y, $glazeA, $glazeB, $border, $only = $PLAIN) {
  for ($x = $x1; $x -le $x2; $x++) {
    for ($z = $z1; $z -le $z2; $z++) {
      if ($x -eq $x1 -or $x -eq $x2 -or $z -eq $z1 -or $z -eq $z2) { Tile $x $y $z $border $only; continue }
      $cell = ([math]::Floor(($x - $x1 - 1) / 2) + [math]::Floor(($z - $z1 - 1) / 2)) % 2
      $glaze = if ($cell -eq 0) { $glazeA } else { $glazeB }
      Tile $x $y $z "minecraft:$($glaze)_glazed_terracotta[facing=$(Turn ($x - $x1 - 1) ($z - $z1 - 1))]" $only
    }
  }
}
# Basket-weave parquet: 2x2 cells of logs, alternately lengthwise and crosswise, in two woods.
function Parquet($x1, $z1, $x2, $z2, $y, $woodA, $woodB) {
  for ($x = $x1; $x -le $x2; $x++) {
    for ($z = $z1; $z -le $z2; $z++) {
      $cell = ([math]::Floor(($x - $x1) / 2) + [math]::Floor(($z - $z1) / 2)) % 2
      $wood = if ($cell -eq 0) { "minecraft:$($woodA)[axis=x]" } else { "minecraft:$($woodB)[axis=z]" }
      Tile $x $y $z $wood
    }
  }
}
function Checker($x1, $z1, $x2, $z2, $y, $a, $b, $only = $PLAIN) {
  for ($x = $x1; $x -le $x2; $x++) { for ($z = $z1; $z -le $z2; $z++) { Tile $x $y $z $(if ((($x + $z) % 2) -eq 0) { $a } else { $b }) $only } }
}

# Ground floor
Mosaic 14 1 30 27 0 'pink' 'white' 'minecraft:magenta_glazed_terracotta[facing=north]'          # the grand hall round the fountain
Mosaic 4 10 9 18 0 'magenta' 'pink' 'minecraft:cherry_planks' 'minecraft:pink_concrete'           # a medallion in the ballroom's chequers...
Mosaic 4 10 9 18 0 'magenta' 'pink' 'minecraft:cherry_planks'                                   # ...over both colours of square
for ($x = 1; $x -le 12; $x++) { Tile $x 0 1 'minecraft:cherry_planks' 'minecraft:pink_concrete'; Tile $x 0 1 'minecraft:cherry_planks'; Tile $x 0 27 'minecraft:cherry_planks' 'minecraft:pink_concrete'; Tile $x 0 27 'minecraft:cherry_planks' }
Mosaic 32 1 43 13 0 'purple' 'magenta' 'minecraft:pink_terracotta'                              # the dining room
Checker 32 15 43 27 0 'minecraft:calcite' 'minecraft:pink_terracotta'                            # the kitchen
# First floor
Parquet 1 1 12 27 7 'stripped_cherry_log' 'stripped_dark_oak_log'                                # the library
Mosaic 14 1 30 27 7 'white' 'light_blue' 'minecraft:pink_glazed_terracotta[facing=east]'        # the gallery round the atrium
Checker 32 1 43 27 7 'minecraft:prismarine_bricks' 'minecraft:dark_prismarine'                  # round the aquarium
# Second floor
Mosaic 14 1 30 27 14 'pink' 'magenta' 'minecraft:cherry_planks'                                 # the upper gallery
Checker 32 15 43 27 14 'minecraft:gold_block' 'minecraft:smooth_quartz' 'minecraft:smooth_quartz' # the treasury, under its carpet's edge
# The master suite's carpet becomes a rug: magenta border, pink field, a white diamond in the middle
for ($x = 1; $x -le 12; $x++) {
  for ($z = 1; $z -le 27; $z++) {
    $c = if ($x -le 2 -or $x -ge 11 -or $z -le 2 -or $z -ge 26) { 'magenta' } elseif ([math]::Abs($x - 6.5) + [math]::Abs($z - 14) -le 5) { 'white' } else { $null }
    if ($c) { Tile $x 15 $z "minecraft:$($c)_carpet" 'minecraft:pink_carpet' }
  }
}
# The towers' floors: a single pinwheel of four glazes each
foreach ($t in @(@(-3,-3),@(41,-3),@(-3,25),@(41,25))) { foreach ($f in 0, 7, 14, 21) { Mosaic ($t[0] + 1) ($t[1] + 1) ($t[0] + 5) ($t[1] + 5) $f 'pink' 'white' 'minecraft:cherry_planks' } }

if ($DryRun) { "$($cmds.Count) commands"; return }
node $cli cmd "execute in minecraft:overworld run forceload add $($OX - 4) $($OZ - 4) $($OX + 48) $($OZ + 32)" 2>&1 | Out-Null
Start-Sleep 2
$changed = 0; $problems = @()
for ($i = 0; $i -lt $cmds.Count; $i += 40) {
  $out = node $cli cmd @($cmds[$i..([math]::Min($i + 40, $cmds.Count) - 1)]) 2>&1
  $changed += @($out | Select-String 'Successfully filled').Count
  $problems += @($out | Select-String 'Unknown|Incorrect|Expected|Invalid|not loaded')
}
node $cli cmd "execute in minecraft:overworld run forceload remove all" 2>&1 | Out-Null
"$($cmds.Count) commands, $changed tiles laid, $($problems.Count) problems"
$problems | Select-Object -First 3 | ForEach-Object { "! $_" }
