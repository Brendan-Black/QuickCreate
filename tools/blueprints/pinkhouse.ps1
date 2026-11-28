# Her pink house: pink walls, a spiky striped pink roof with spires, a chimney, a library, a pink bed, and an aquarium
# with an axolotl of every colour. Coordinates are relative to $O; the floor is y 0, the door on the north side (z 0).
param([int]$OX = -680, [int]$OY = 71, [int]$OZ = 86, [switch]$DryRun)
$ErrorActionPreference = 'Stop'
# Builds straight into a running server through GraftKit's cli (GRAFTKIT_CLI: the path to its src/cli.ts).
$cli = $env:GRAFTKIT_CLI
$cmds = New-Object System.Collections.Generic.List[string]
function A([int]$x, [int]$y, [int]$z) { "$($OX + $x) $($OY + $y) $($OZ + $z)" }
function Fill($x1,$y1,$z1,$x2,$y2,$z2,$block,$mode = '') { $cmds.Add("execute in minecraft:overworld run fill $(A $x1 $y1 $z1) $(A $x2 $y2 $z2) $block $mode".Trim()) }
function Put($x,$y,$z,$block) { $cmds.Add("execute in minecraft:overworld run setblock $(A $x $y $z) $block") }
function Raw($c) { $cmds.Add($c) }

# --- Site
Fill -4 0 -5 18 12 15 'minecraft:air'
Fill -4 13 -5 18 26 15 'minecraft:air'
Fill -4 -5 -5 18 -2 15 'minecraft:dirt'
Fill -4 -1 -5 18 -1 15 'minecraft:grass_block'

# --- Shell: pink walls, cherry floor and ceiling, cherry-log corners, white trim
Fill 0 0 0 14 6 10 'minecraft:pink_concrete' 'hollow'
Fill 1 0 1 13 0 9 'minecraft:cherry_planks'
Fill 1 6 1 13 6 9 'minecraft:cherry_planks'
foreach ($c in @(@(0,0),@(14,0),@(0,10),@(14,10))) { Fill $c[0] 0 $c[1] $c[0] 6 $c[1] 'minecraft:cherry_log' }
Fill 0 0 0 14 0 0 'minecraft:white_concrete'; Fill 0 0 10 14 0 10 'minecraft:white_concrete'; Fill 0 0 0 0 0 10 'minecraft:white_concrete'; Fill 14 0 0 14 0 10 'minecraft:white_concrete'
# windows of pink glass
foreach ($x in 2, 5, 9, 12) { Fill $x 2 0 $x 4 0 'minecraft:pink_stained_glass'; Fill $x 2 10 $x 4 10 'minecraft:pink_stained_glass' }
foreach ($z in 3, 7) { Fill 0 2 $z 0 4 $z 'minecraft:pink_stained_glass'; Fill 14 2 $z 14 4 $z 'minecraft:pink_stained_glass' }
# the door, with a pink awning of lanterns
Put 7 1 0 'minecraft:cherry_door[facing=south,half=lower,hinge=left]'; Put 7 2 0 'minecraft:cherry_door[facing=south,half=upper,hinge=left]'
Put 7 0 -1 'minecraft:cherry_stairs[facing=south]'
Put 6 3 -1 'minecraft:lantern[hanging=false]'; Put 8 3 -1 'minecraft:lantern[hanging=false]'
Put 6 2 -1 'minecraft:cherry_fence'; Put 8 2 -1 'minecraft:cherry_fence'; Put 6 1 -1 'minecraft:cherry_fence'; Put 8 1 -1 'minecraft:cherry_fence'
Fill 7 -1 -12 7 -1 -2 'minecraft:pink_concrete_powder'   # a pink path out front

# --- Roof: a steep gable in stripes of pink, magenta and pink terracotta, overhanging the walls
$stripes = @('minecraft:pink_concrete', 'minecraft:magenta_concrete', 'minecraft:pink_terracotta')
for ($k = 0; $k -le 5; $k++) {
  $b = $stripes[$k % 3]
  Fill -1 (7 + $k) $k 15 (7 + $k) $k $b
  Fill -1 (7 + $k) (10 - $k) 15 (7 + $k) (10 - $k) $b
  Fill 0 (7 + $k) ($k + 1) 0 (7 + $k) (9 - $k) 'minecraft:pink_concrete'      # gable ends
  Fill 14 (7 + $k) ($k + 1) 14 (7 + $k) (9 - $k) 'minecraft:pink_concrete'
}
Fill -1 6 -1 15 6 -1 'minecraft:magenta_concrete'; Fill -1 6 11 15 6 11 'minecraft:magenta_concrete'   # eaves
# spikes: tall spires along the ridge, shorter ones at the eaves' corners
foreach ($x in 0, 7, 14) {
  $h = if ($x -eq 7) { 7 } else { 5 }
  Fill $x 13 5 $x (12 + $h) 5 'minecraft:magenta_concrete'
  Put $x (13 + $h) 5 'minecraft:pink_stained_glass'; Put $x (14 + $h) 5 'minecraft:end_rod'
  foreach ($dz in 4, 6) { Put $x 13 $dz 'minecraft:pink_concrete'; Put $x 14 $dz 'minecraft:pink_terracotta' }
}
foreach ($c in @(@(-1,-1),@(15,-1),@(-1,11),@(15,11))) { Fill $c[0] 7 $c[1] $c[0] 9 $c[1] 'minecraft:pink_terracotta'; Put $c[0] 10 $c[1] 'minecraft:end_rod' }

# --- Chimney: brick, from a fireplace in the bedroom up through the roof, smoking
Fill 13 1 8 13 15 8 'minecraft:bricks'
Fill 12 1 9 13 3 9 'minecraft:bricks'; Put 12 1 8 'minecraft:campfire[lit=true,signal_fire=false]'
Put 13 16 8 'minecraft:campfire[lit=true,signal_fire=true]'

# --- Library (west): walls of books, enchanting table, lectern, a reading chair
Fill 1 1 1 1 4 9 'minecraft:bookshelf'
Fill 2 1 9 4 4 9 'minecraft:bookshelf'; Fill 2 1 1 4 3 1 'minecraft:bookshelf'
Put 3 1 5 'minecraft:enchanting_table'; Put 3 1 7 'minecraft:lectern[facing=north]'
Put 4 1 3 'minecraft:cherry_stairs[facing=west]'; Fill 2 1 3 4 1 7 'minecraft:magenta_carpet' 'replace minecraft:air'
Put 3 5 5 'minecraft:lantern[hanging=true]'

# --- Aquarium (middle): a glass tank with sea lanterns on its floor
Fill 5 0 4 9 4 9 'minecraft:glass' 'hollow'
Fill 6 1 5 8 3 8 'minecraft:water'
Put 6 0 5 'minecraft:sea_lantern'; Put 8 0 8 'minecraft:sea_lantern'; Put 7 0 6 'minecraft:sea_lantern'
Put 6 1 8 'minecraft:seagrass'; Put 8 1 5 'minecraft:seagrass'; Put 7 1 7 'minecraft:tall_seagrass[half=lower]'; Put 7 2 7 'minecraft:tall_seagrass[half=upper]'
Put 6 1 6 'minecraft:brain_coral_block'; Put 8 1 7 'minecraft:bubble_coral_block'

# --- Bedroom (east): a pink bed, pink carpet, candles, a chest
Fill 10 1 1 13 1 7 'minecraft:pink_carpet'
Put 11 1 1 'minecraft:pink_bed[facing=north,part=head]'; Put 11 1 2 'minecraft:pink_bed[facing=north,part=foot]'
Put 13 1 1 'minecraft:chest[facing=west]'; Put 10 1 1 'minecraft:potted_cherry_sapling'
Put 12 1 1 'minecraft:pink_candle[candles=3,lit=true]'
Put 11 5 4 'minecraft:lantern[hanging=true]'; Put 7 5 2 'minecraft:lantern[hanging=true]'

# --- Garden: pink flowers and cherry saplings
$flowers = @('minecraft:pink_tulip', 'minecraft:allium', 'minecraft:pink_petals', 'minecraft:pink_tulip')
for ($x = -3; $x -le 17; $x += 2) { Put $x 0 -3 $flowers[($x + 3) % 4]; Put $x 0 13 $flowers[($x + 4) % 4] }

# --- Axolotls: two of every colour in the tank. Their colours are 0 lucy (pink), 1 wild (brown), 2 gold, 3 cyan, 4 blue.
$names = @('Pinky', 'Cocoa', 'Goldie', 'Sky', 'Blueberry')
for ($v = 0; $v -le 4; $v++) {
  foreach ($k in 0, 1) {
    $x = $OX + 6.5 + ($v % 3); $z = $OZ + 5.5 + $k * 2 + ($v -band 1)
    Raw "execute in minecraft:overworld run summon minecraft:axolotl $x $($OY + 1.1) $z {Variant:$v,PersistenceRequired:1b,Invulnerable:1b,FromBucket:1b,CustomName:`"$($names[$v])`",Tags:[`"pinkhouse`"]}"
  }
}

if ($DryRun) { $cmds; "$($cmds.Count) commands"; return }
for ($i = 0; $i -lt $cmds.Count; $i += 25) {
  $part = $cmds[$i..([math]::Min($i + 25, $cmds.Count) - 1)]
  node $cli cmd @part 2>&1 | Select-String -Pattern 'Unknown|Incorrect|Expected|Invalid|too many|not loaded|Could not' | ForEach-Object { "! $_" }
}
"$($cmds.Count) commands sent"
