# Her palace: five times the old mansion. A three-storey white-and-pink palace, 45 x 29, with a three-storey atrium under
# a pink glass dome, four towers with pink spires, a ballroom, dining room, kitchen, library, axolotl aquarium, master
# suite, guest room and treasury, and gardens with a fountain and cherry trees. Coordinates are relative to $O (its
# north-west corner, ground floor y 0); the entrance faces south, toward home.
param([int]$OX = -722, [int]$OY = 70, [int]$OZ = 2, [switch]$DryRun)
$ErrorActionPreference = 'Stop'
# Builds straight into a running server through GraftKit's cli (GRAFTKIT_CLI: the path to its src/cli.ts).
$cli = $env:GRAFTKIT_CLI
$cmds = New-Object System.Collections.Generic.List[string]
function A([int]$x, [int]$y, [int]$z) { "$($OX + $x) $($OY + $y) $($OZ + $z)" }
function Fill($x1,$y1,$z1,$x2,$y2,$z2,$block,$mode = '') { $cmds.Add("execute in minecraft:overworld run fill $(A $x1 $y1 $z1) $(A $x2 $y2 $z2) $block $mode".Trim()) }
function Put($x,$y,$z,$block) { $cmds.Add("execute in minecraft:overworld run setblock $(A $x $y $z) $block") }
function Feature($x,$y,$z,$name) { $cmds.Add("execute in minecraft:overworld run place feature $name $(A $x $y $z)") }

$W = 44; $D = 28   # the building spans x 0..44, z 0..28
$FLOORS = @(0, 7, 14); $ROOF = 21
$WALL = 'minecraft:quartz_bricks'; $FLOOR = 'minecraft:smooth_quartz'; $PILLAR = 'minecraft:quartz_pillar'
$TRIM = 'minecraft:cherry_planks'; $GOLD = 'minecraft:gold_block'; $GLASS = 'minecraft:pink_stained_glass'

# --- Site: levelled, grass on top, dirt beneath, in tiles small enough for /fill
for ($ax = -6; $ax -le $W + 8; $ax += 22) {
  for ($az = -4; $az -le $D + 12; $az += 22) {
    $bx = [math]::Min($ax + 21, $W + 8); $bz = [math]::Min($az + 21, $D + 12)
    Fill $ax 0 $az $bx 22 $bz 'minecraft:air'
    Fill $ax 23 $az $bx 44 $bz 'minecraft:air'
    Fill $ax -12 $az $bx -2 $bz 'minecraft:dirt'
    Fill $ax -1 $az $bx -1 $bz 'minecraft:grass_block'
  }
}

# --- Shell, floors and roof
Fill 0 0 0 $W $ROOF $D $WALL 'hollow'
foreach ($f in $FLOORS) { Fill 1 $f 1 ($W - 1) $f ($D - 1) $FLOOR }
Fill 1 $ROOF 1 ($W - 1) $ROOF ($D - 1) 'minecraft:smooth_quartz'
# pillars every six blocks, cherry and gold bands at each floor line and the roofline
for ($x = 0; $x -le $W; $x += 4) { Fill $x 0 0 $x $ROOF 0 $PILLAR; Fill $x 0 $D $x $ROOF $D $PILLAR }
for ($z = 0; $z -le $D; $z += 4) { Fill 0 0 $z 0 $ROOF $z $PILLAR; Fill $W 0 $z $W $ROOF $z $PILLAR }
foreach ($y in 7, 14, 21) {
  $b = if ($y -eq 21) { $GOLD } else { $TRIM }
  Fill -1 $y -1 ($W + 1) $y -1 $b; Fill -1 $y ($D + 1) ($W + 1) $y ($D + 1) $b
  Fill -1 $y -1 -1 $y ($D + 1) $b; Fill ($W + 1) $y -1 ($W + 1) $y ($D + 1) $b
}
# windows: three panes of pink glass in every bay, on every floor, capped with chiselled quartz
foreach ($f in $FLOORS) {
  for ($x = 1; $x -lt $W; $x += 4) {
    Fill $x ($f + 2) 0 ($x + 2) ($f + 5) 0 $GLASS; Fill $x ($f + 2) $D ($x + 2) ($f + 5) $D $GLASS
    Fill ($x + 1) ($f + 6) 0 ($x + 1) ($f + 6) 0 'minecraft:chiseled_quartz_block'; Fill ($x + 1) ($f + 6) $D ($x + 1) ($f + 6) $D 'minecraft:chiseled_quartz_block'
  }
  for ($z = 1; $z -lt $D; $z += 4) {
    Fill 0 ($f + 2) $z 0 ($f + 5) ($z + 2) $GLASS; Fill $W ($f + 2) $z $W ($f + 5) ($z + 2) $GLASS
  }
}
# ceiling lights
foreach ($f in 7, 14, 21) { for ($x = 3; $x -lt $W; $x += 6) { for ($z = 3; $z -lt $D; $z += 6) { Put $x $f $z 'minecraft:sea_lantern' } } }

# --- Entrance: a grand doorway, a portico on quartz columns, steps and a pink carpet
Fill 20 1 $D 24 5 $D 'minecraft:air'
Fill 20 1 $D 24 2 $D 'minecraft:air'
foreach ($x in 20, 21, 23, 24) {
  $hinge = if ($x -le 21) { 'right' } else { 'left' }
  Put $x 1 $D "minecraft:cherry_door[facing=north,half=lower,hinge=$hinge]"; Put $x 2 $D "minecraft:cherry_door[facing=north,half=upper,hinge=$hinge]"
}
Fill 20 3 $D 24 5 $D $GLASS
Fill 17 7 ($D + 1) 27 7 ($D + 6) 'minecraft:smooth_quartz_slab[type=bottom]'
foreach ($x in 17, 27) { foreach ($z in ($D + 2), ($D + 6)) { Fill $x 0 $z $x 6 $z $PILLAR; Put $x 7 $z $GOLD } }
Fill 18 0 ($D + 1) 26 0 ($D + 6) 'minecraft:polished_diorite'
Fill 18 0 ($D + 7) 26 0 ($D + 7) 'minecraft:quartz_stairs[facing=north]'
Fill 22 1 ($D + 1) 22 1 ($D + 6) 'minecraft:pink_carpet'
foreach ($x in 18, 26) { Put $x 6 ($D + 4) 'minecraft:lantern[hanging=true]' }

# --- Atrium: open through all three floors under the dome, with a fountain and a chandelier
Fill 17 7 8 27 7 20 'minecraft:air'; Fill 17 14 8 27 14 20 'minecraft:air'; Fill 17 21 8 27 21 20 'minecraft:air'
foreach ($y in 8, 15) {
  Fill 16 $y 7 28 $y 7 'minecraft:white_stained_glass_pane'; Fill 16 $y 21 28 $y 21 'minecraft:white_stained_glass_pane'
  Fill 16 $y 7 16 $y 21 'minecraft:white_stained_glass_pane'; Fill 28 $y 7 28 $y 21 'minecraft:white_stained_glass_pane'
}
Fill 19 0 11 25 1 17 'minecraft:quartz_bricks' 'hollow'
Fill 20 1 12 24 1 16 'minecraft:water'
Fill 22 1 14 22 4 14 'minecraft:quartz_pillar'; Put 22 5 14 'minecraft:water'
Put 21 0 13 'minecraft:sea_lantern'; Put 23 0 15 'minecraft:sea_lantern'
# the chandelier: chains from the dome's crown, rings of lanterns and end rods
Fill 22 22 14 22 30 14 'minecraft:iron_chain'
foreach ($r in @(@(17, 3), @(13, 5))) {
  $y = $r[0]; $rad = $r[1]
  for ($k = 0; $k -lt 12; $k++) {
    $a = $k * [math]::PI / 6
    $x = 22 + [int][math]::Round($rad * [math]::Cos($a)); $z = 14 + [int][math]::Round($rad * [math]::Sin($a))
    Put $x $y $z 'minecraft:gold_block'; Put $x ($y - 1) $z 'minecraft:lantern[hanging=true]'
  }
  Fill (22 - $rad) $y 14 (22 + $rad) $y 14 'minecraft:end_rod[facing=east]' 'replace minecraft:air'
  Fill 22 $y (14 - $rad) 22 $y (14 + $rad) 'minecraft:end_rod[facing=south]' 'replace minecraft:air'
}
Fill 22 18 14 22 21 14 'minecraft:iron_chain'

# --- Grand staircases: up the west side of the atrium to the first floor, up the east side to the second
for ($i = 0; $i -le 5; $i++) {
  Fill 14 (1 + $i) (26 - $i) 15 (1 + $i) (26 - $i) 'minecraft:quartz_stairs[facing=north]'
  Fill 29 (8 + $i) (26 - $i) 30 (8 + $i) (26 - $i) 'minecraft:quartz_stairs[facing=north]'
}
Fill 14 7 20 15 7 26 'minecraft:air'; Fill 29 14 20 30 14 26 'minecraft:air'
Fill 14 1 27 15 1 27 'minecraft:pink_carpet'

# --- Ground floor, west: the ballroom, chequered pink and white
for ($x = 1; $x -le 12; $x++) { for ($z = 1; $z -le 27; $z += 1) { if ((($x + $z) % 2) -eq 0) { Put $x 0 $z 'minecraft:pink_concrete' } } }
Fill 13 1 1 13 6 27 $WALL; Fill 13 1 12 13 4 16 'minecraft:air'
foreach ($z in 7, 21) { Fill 6 4 $z 6 6 $z 'minecraft:iron_chain'; Put 6 3 $z 'minecraft:lantern[hanging=true]'; Put 5 4 $z 'minecraft:end_rod'; Put 7 4 $z 'minecraft:end_rod' }
Put 2 1 14 'minecraft:jukebox'; foreach ($z in 12, 13, 15, 16) { Put 1 1 $z 'minecraft:note_block' }
# --- Ground floor, east: dining room (north) and kitchen (south)
Fill 31 1 1 31 6 27 $WALL; Fill 31 1 12 31 4 16 'minecraft:air'
Fill 32 1 14 43 6 14 $WALL; Fill 37 1 14 38 3 14 'minecraft:air'
Fill 34 1 6 41 1 8 'minecraft:quartz_slab[type=top]'
Fill 34 1 5 41 1 5 'minecraft:cherry_stairs[facing=south]'; Fill 34 1 9 41 1 9 'minecraft:cherry_stairs[facing=north]'
foreach ($x in 35, 38, 40) { Put $x 2 7 'minecraft:candle_cake' }
Put 37 5 7 'minecraft:iron_chain'; Put 37 4 7 'minecraft:lantern[hanging=true]'
Fill 33 1 27 42 1 27 'minecraft:smoker[facing=north]'; Fill 43 1 16 43 1 26 'minecraft:barrel[facing=west]'
Put 33 1 16 'minecraft:crafting_table'; Put 34 1 16 'minecraft:furnace[facing=south]'; Put 35 1 16 'minecraft:blast_furnace[facing=south]'; Put 36 1 16 'minecraft:cauldron'

# --- First floor, west: the library
Fill 13 8 1 13 13 27 $WALL; Fill 13 8 12 13 11 16 'minecraft:air'
Fill 1 8 1 12 11 1 'minecraft:bookshelf'; Fill 1 8 27 12 11 27 'minecraft:bookshelf'; Fill 1 8 1 1 11 27 'minecraft:bookshelf'
foreach ($z in 6, 11, 17, 22) { Fill 5 8 $z 9 10 $z 'minecraft:bookshelf' }
Put 3 8 14 'minecraft:enchanting_table'; Fill 2 8 12 4 8 16 'minecraft:magenta_carpet' 'replace minecraft:air'; Put 3 8 14 'minecraft:enchanting_table'
Put 10 8 14 'minecraft:lectern[facing=west]'; Put 11 8 3 'minecraft:cherry_stairs[facing=west]'; Put 11 8 25 'minecraft:cherry_stairs[facing=west]'
# --- First floor, east: the aquarium, a great tank of axolotls
Fill 31 8 1 31 13 27 $WALL; Fill 31 8 12 31 11 16 'minecraft:air'
Fill 33 7 3 43 12 25 'minecraft:glass' 'hollow'
Fill 34 8 4 42 11 24 'minecraft:water'
Fill 34 7 4 42 7 24 'minecraft:sand'
foreach ($z in 6, 12, 18, 23) { Put 36 7 $z 'minecraft:sea_lantern'; Put 40 7 ($z - 2) 'minecraft:sea_lantern' }
foreach ($p in @(@(35,6),@(41,9),@(37,15),@(40,20),@(35,22))) { Put $p[0] 8 $p[1] 'minecraft:brain_coral_block'; Put $p[0] 9 $p[1] 'minecraft:fire_coral' }
foreach ($p in @(@(38,5),@(36,10),@(41,14),@(38,19),@(39,24))) { Put $p[0] 8 $p[1] 'minecraft:tall_seagrass[half=lower]'; Put $p[0] 9 $p[1] 'minecraft:tall_seagrass[half=upper]' }

# --- Second floor, west: the master suite, with a canopied pink bed
Fill 13 15 1 13 20 27 $WALL; Fill 13 15 12 13 18 16 'minecraft:air'
Fill 1 15 1 12 15 27 'minecraft:pink_carpet'
Put 5 15 3 'minecraft:pink_bed[facing=north,part=head]'; Put 5 15 4 'minecraft:pink_bed[facing=north,part=foot]'
Put 6 15 3 'minecraft:pink_bed[facing=north,part=head]'; Put 6 15 4 'minecraft:pink_bed[facing=north,part=foot]'
foreach ($p in @(@(4,2),@(7,2),@(4,5),@(7,5))) { Fill $p[0] 15 $p[1] $p[0] 17 $p[1] 'minecraft:cherry_fence' }
Fill 4 18 2 7 18 5 'minecraft:pink_wool'
Put 3 15 2 'minecraft:pink_candle[candles=4,lit=true]'; Put 8 15 2 'minecraft:pink_candle[candles=4,lit=true]'
Fill 1 15 10 1 15 13 'minecraft:chest[facing=east]'
Put 10 15 25 'minecraft:potted_cherry_sapling'; Put 2 15 25 'minecraft:potted_flowering_azalea_bush'; Put 6 15 25 'minecraft:cherry_stairs[facing=north]'
# --- Second floor, east: guest room (north) and treasury (south)
Fill 31 15 1 31 20 27 $WALL; Fill 31 15 12 31 18 16 'minecraft:air'
Fill 32 15 14 43 20 14 $WALL; Fill 37 15 14 38 17 14 'minecraft:air'
Put 40 15 2 'minecraft:light_blue_bed[facing=north,part=head]'; Put 40 15 3 'minecraft:light_blue_bed[facing=north,part=foot]'
Fill 33 15 1 43 15 12 'minecraft:light_blue_carpet' 'replace minecraft:air'
$treasure = @('minecraft:gold_block','minecraft:diamond_block','minecraft:emerald_block','minecraft:netherite_block','minecraft:amethyst_block','minecraft:lapis_block','minecraft:redstone_block','minecraft:copper_block')
$i = 0; foreach ($x in 34, 38, 42) { foreach ($z in 18, 24) { if ($i -lt 6) { Put $x 15 $z 'minecraft:quartz_pillar'; Put $x 16 $z $treasure[$i] }; $i++ } }
Fill 33 15 16 43 15 27 'minecraft:red_carpet' 'replace minecraft:air'
Put 36 15 27 'minecraft:chest[facing=north]'; Put 40 15 27 'minecraft:chest[facing=north]'

# --- Roof: a balustrade, the dome and four towers with spires
Fill 0 22 0 $W 22 0 'minecraft:quartz_slab'; Fill 0 22 $D $W 22 $D 'minecraft:quartz_slab'; Fill 0 22 0 0 22 $D 'minecraft:quartz_slab'; Fill $W 22 0 $W 22 $D 'minecraft:quartz_slab'
# the dome: a hemisphere of pink glass, gold-ribbed, crowned with a gold spire
$R = 9
for ($dy = 0; $dy -le $R; $dy++) {
  $rad = [math]::Sqrt([math]::Max(0.0, $R * $R - $dy * $dy))
  $inner = [math]::Sqrt([math]::Max(0.0, ($R - 1) * ($R - 1) - $dy * $dy))
  $ri = [int][math]::Floor($rad)
  for ($dz = -$ri; $dz -le $ri; $dz++) {
    $half = [int][math]::Floor([math]::Sqrt([math]::Max(0.0, $rad * $rad - $dz * $dz)))
    $ihalf = if ([math]::Abs($dz) -lt $inner) { [int][math]::Floor([math]::Sqrt([math]::Max(0.0, $inner * $inner - $dz * $dz))) } else { -1 }
    $blk = if ($dz -eq 0 -or ($dy % 3) -eq 0) { $GOLD } else { 'minecraft:pink_stained_glass' }
    if ($ihalf -lt 0) { Fill (22 - $half) (21 + $dy) (14 + $dz) (22 + $half) (21 + $dy) (14 + $dz) $blk }
    else {
      Fill (22 - $half) (21 + $dy) (14 + $dz) (22 - $ihalf - 1) (21 + $dy) (14 + $dz) $blk
      Fill (22 + $ihalf + 1) (21 + $dy) (14 + $dz) (22 + $half) (21 + $dy) (14 + $dz) $blk
    }
  }
}
Fill 22 31 14 22 34 14 $GOLD; Put 22 35 14 'minecraft:end_rod'
# towers at the corners: 7x7 quartz, pink-glass windows, then a stepped pink spire
foreach ($c in @(@(-3,-3),@(($W - 3),-3),@(-3,($D - 3)),@(($W - 3),($D - 3)))) {
  $tx = $c[0]; $tz = $c[1]
  Fill $tx 0 $tz ($tx + 6) 28 ($tz + 6) $WALL 'hollow'
  Fill ($tx + 1) 1 ($tz + 1) ($tx + 5) 27 ($tz + 5) 'minecraft:air'
  foreach ($f in 0, 7, 14, 21) { Fill ($tx + 1) $f ($tz + 1) ($tx + 5) $f ($tz + 5) $FLOOR }
  foreach ($y in 3, 10, 17, 24) { Fill ($tx + 3) $y $tz ($tx + 3) ($y + 2) $tz $GLASS; Fill ($tx + 3) $y ($tz + 6) ($tx + 3) ($y + 2) ($tz + 6) $GLASS; Fill $tx $y ($tz + 3) $tx ($y + 2) ($tz + 3) $GLASS; Fill ($tx + 6) $y ($tz + 3) ($tx + 6) ($y + 2) ($tz + 3) $GLASS }
  Fill ($tx - 1) 28 ($tz - 1) ($tx + 7) 28 ($tz + 7) $GOLD
  $spire = @('minecraft:pink_concrete', 'minecraft:magenta_concrete', 'minecraft:cherry_planks', 'minecraft:pink_concrete')
  for ($k = 0; $k -le 3; $k++) { Fill ($tx + $k) (29 + 2 * $k) ($tz + $k) ($tx + 6 - $k) (30 + 2 * $k) ($tz + 6 - $k) $spire[$k] }
  Fill ($tx + 3) 37 ($tz + 3) ($tx + 3) 39 ($tz + 3) $GOLD; Put ($tx + 3) 40 ($tz + 3) 'minecraft:end_rod'
  Put ($tx + 3) 20 ($tz + 3) 'minecraft:lantern[hanging=true]'
}

# --- Gardens: a fountain plaza in front, flower beds, hedges, cherry trees, lamp posts, a path toward home
Fill 15 -1 ($D + 8) 29 -1 ($D + 12) 'minecraft:smooth_quartz'
Fill 19 0 ($D + 8) 25 1 ($D + 12) 'minecraft:quartz_bricks' 'hollow'
Fill 20 1 ($D + 9) 24 1 ($D + 11) 'minecraft:water'
Fill 22 0 ($D + 10) 22 3 ($D + 10) 'minecraft:quartz_pillar'; Put 22 4 ($D + 10) 'minecraft:water'
Fill 21 -1 ($D + 12) 23 -1 ($D + 18) 'minecraft:pink_concrete_powder'
$flowers = @('minecraft:pink_tulip','minecraft:allium','minecraft:peony[half=lower]','minecraft:lilac[half=lower]','minecraft:oxeye_daisy','minecraft:cornflower','minecraft:lily_of_the_valley','minecraft:red_tulip')
for ($x = -4; $x -le $W + 4; $x++) { foreach ($z in ($D + 3), ($D + 4)) { if ($x -lt 16 -or $x -gt 28) { $fl = $flowers[($x + $z) % $flowers.Count]; Put $x 0 $z $fl; if ($fl -like '*half=lower*') { Put $x 1 $z ($fl -replace 'lower', 'upper') } } } }
Fill -5 0 -5 ($W + 5) 0 -5 'minecraft:flowering_azalea_leaves[persistent=true]'; Fill -5 0 -5 -5 0 ($D + 6) 'minecraft:flowering_azalea_leaves[persistent=true]'; Fill ($W + 5) 0 -5 ($W + 5) 0 ($D + 6) 'minecraft:flowering_azalea_leaves[persistent=true]'
foreach ($p in @(@(-2,$D + 9),@(8,$D + 10),@(36,$D + 10),@(46,$D + 9),@(-3,12),@(47,12))) { Feature $p[0] 0 $p[1] 'minecraft:cherry' }
foreach ($x in 6, 14, 30, 38) { Fill $x 0 ($D + 7) $x 2 ($D + 7) 'minecraft:quartz_pillar'; Put $x 3 ($D + 7) 'minecraft:lantern' }

if ($DryRun) { "$($cmds.Count) commands"; return }
node $cli cmd "execute in minecraft:overworld run forceload add $($OX - 12) $($OZ - 10) $($OX + $W + 12) $($OZ + $D + 22)" 2>&1 | Out-Null
Start-Sleep 3
$problems = @()
for ($i = 0; $i -lt $cmds.Count; $i += 30) {
  $part = $cmds[$i..([math]::Min($i + 30, $cmds.Count) - 1)]
  $problems += @(node $cli cmd @part 2>&1 | Select-String -Pattern 'Unknown|Incorrect|Expected|Invalid|too many|not loaded|Could not')
}
node $cli cmd "execute in minecraft:overworld run forceload remove all" 2>&1 | Out-Null
"$($cmds.Count) commands sent, $($problems.Count) problems"
$problems | Select-Object -First 5 | ForEach-Object { "! $_" }
