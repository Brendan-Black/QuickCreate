# Builds a two-storey quartz-and-gold mansion with a pool, through GraftKit's RCON. Coordinates are relative to $O.
param([int]$OX = -712, [int]$OY = 63, [int]$OZ = 54, [switch]$DryRun)
$ErrorActionPreference = 'Stop'
# Builds straight into a running server through GraftKit's cli (GRAFTKIT_CLI: the path to its src/cli.ts).
$cli = $env:GRAFTKIT_CLI
$cmds = New-Object System.Collections.Generic.List[string]
function A([int]$x, [int]$y, [int]$z) { "$($OX + $x) $($OY + $y) $($OZ + $z)" }
function Fill($x1,$y1,$z1,$x2,$y2,$z2,$block,$mode = '') { $cmds.Add("execute in minecraft:overworld run fill $(A $x1 $y1 $z1) $(A $x2 $y2 $z2) $block $mode".Trim()) }
function Put($x,$y,$z,$block) { $cmds.Add("execute in minecraft:overworld run setblock $(A $x $y $z) $block") }

# House: x 0..20, z 0..14. Ground floor y 0 (standing at 1), upper floor y 6, roof y 12. Pool z 16..21. Entrance on x=0 (west).
# --- Site: clear above, level the ground at y -1, dirt beneath
Fill -10 0 -4 26 13 26 'minecraft:air'
Fill -10 14 -4 26 27 26 'minecraft:air'
Fill -10 -5 -4 26 -2 26 'minecraft:dirt'
Fill -10 -1 -4 26 -1 26 'minecraft:grass_block'

# --- Shell: two hollow quartz boxes sharing the upper floor
Fill 0 0 0 20 6 14 'minecraft:quartz_bricks' 'hollow'
Fill 0 6 0 20 12 14 'minecraft:quartz_bricks' 'hollow'
Fill 1 0 1 19 0 13 'minecraft:polished_diorite'
Fill 1 6 1 19 6 13 'minecraft:dark_oak_planks'
# corner pillars and gold trim at each floor line
foreach ($c in @(@(0,0),@(20,0),@(0,14),@(20,14))) { Fill $c[0] 0 $c[1] $c[0] 13 $c[1] 'minecraft:quartz_pillar' }
foreach ($y in 6, 12) {
  Fill 0 $y 0 20 $y 0 'minecraft:gold_block'; Fill 0 $y 14 20 $y 14 'minecraft:gold_block'
  Fill 0 $y 0 0 $y 14 'minecraft:gold_block'; Fill 20 $y 0 20 $y 14 'minecraft:gold_block'
}
# --- Windows: tall glass on every wall, both floors
foreach ($y in @(@(2,4), @(8,10))) {
  foreach ($x in 2, 6, 12, 16) { Fill $x $y[0] 0 ($x + 2) $y[1] 0 'minecraft:glass'; Fill $x $y[0] 14 ($x + 2) $y[1] 14 'minecraft:glass' }
  foreach ($z in 2, 10) { Fill 0 $y[0] $z 0 $y[1] ($z + 2) 'minecraft:glass'; Fill 20 $y[0] $z 20 $y[1] ($z + 2) 'minecraft:glass' }
}
# --- Ceiling lights: sea lanterns set into both ceilings
foreach ($x in 3, 7, 13, 17) { foreach ($z in 3, 11) { Put $x 6 $z 'minecraft:sea_lantern'; Put $x 12 $z 'minecraft:sea_lantern' } }

# --- Entrance: grand doorway on the west wall with gold columns, steps and lanterns
Fill 0 1 6 0 4 8 'minecraft:air'
Put 0 5 7 'minecraft:chiseled_quartz_block'
Put 0 1 7 'minecraft:dark_oak_door[facing=east,half=lower,hinge=left]'; Put 0 2 7 'minecraft:dark_oak_door[facing=east,half=upper,hinge=left]'
Put 0 1 6 'minecraft:dark_oak_door[facing=east,half=lower,hinge=right]'; Put 0 2 6 'minecraft:dark_oak_door[facing=east,half=upper,hinge=right]'
Put 0 1 8 'minecraft:dark_oak_door[facing=east,half=lower,hinge=left]'; Put 0 2 8 'minecraft:dark_oak_door[facing=east,half=upper,hinge=left]'
Fill 0 3 6 0 4 8 'minecraft:glass'
Fill -1 0 5 -1 0 9 'minecraft:quartz_stairs[facing=east]'
foreach ($z in 4, 10) { Fill -1 0 $z -1 4 $z 'minecraft:gold_block'; Put -1 5 $z 'minecraft:lantern' }
Fill -12 -1 7 -2 -1 7 'minecraft:polished_andesite'   # path toward the bed

# --- Ground floor
Fill 1 1 7 19 1 7 'minecraft:red_carpet'                                     # runner from the door
foreach ($x in 5, 10, 15) { Put $x 5 7 'minecraft:chain'; Put $x 4 7 'minecraft:lantern[hanging=true]' }   # chandeliers
# living room (north-west): fireplace and sofa
Fill 2 1 1 6 4 1 'minecraft:polished_blackstone_bricks'; Put 4 1 1 'minecraft:campfire'; Put 4 2 1 'minecraft:air'
Fill 2 1 4 6 1 4 'minecraft:dark_oak_stairs[facing=north]'; Fill 2 1 2 6 1 3 'minecraft:white_carpet'
Put 1 1 4 'minecraft:potted_azalea_bush'; Put 7 1 4 'minecraft:potted_azalea_bush'
# library (south-west): bookshelves, enchanting table, lectern
Fill 1 1 13 7 3 13 'minecraft:bookshelf'; Fill 1 1 10 1 3 12 'minecraft:bookshelf'
Put 4 1 11 'minecraft:enchanting_table'; Put 2 1 9 'minecraft:lectern[facing=east]'
Fill 3 1 10 5 1 12 'minecraft:purple_carpet'; Put 4 1 11 'minecraft:enchanting_table'
# dining room (north-east): long table and chairs
Fill 12 1 3 18 1 3 'minecraft:quartz_slab[type=top]'
Fill 12 1 2 18 1 2 'minecraft:spruce_stairs[facing=south]'; Fill 12 1 4 18 1 4 'minecraft:spruce_stairs[facing=north]'
Put 15 2 3 'minecraft:candle_cake'
# kitchen (south-east)
Fill 16 1 13 19 1 13 'minecraft:smoker[facing=north]'; Put 19 1 12 'minecraft:barrel[facing=up]'; Put 19 1 11 'minecraft:crafting_table'; Put 19 1 10 'minecraft:furnace[facing=west]'
# staircase up along the back wall, x 9..13, z 12..13
for ($k = 0; $k -le 4; $k++) { Fill (9 + $k) (1 + $k) 12 (9 + $k) (1 + $k) 13 'minecraft:quartz_stairs[facing=east]' }
Fill 11 6 12 14 6 13 'minecraft:air'

# --- Upper floor
# master bedroom (west): two beds, carpet, lamps
Fill 1 7 1 8 7 13 'minecraft:white_carpet'
Put 3 7 1 'minecraft:red_bed[facing=north,part=head]'; Put 3 7 2 'minecraft:red_bed[facing=north,part=foot]'
Put 6 7 1 'minecraft:light_blue_bed[facing=north,part=head]'; Put 6 7 2 'minecraft:light_blue_bed[facing=north,part=foot]'
foreach ($x in 2, 4, 5, 7) { Put $x 7 1 'minecraft:end_rod' }
Fill 1 7 13 4 7 13 'minecraft:chest[facing=north]'
# treasure gallery (east): pedestals with gold, diamond, emerald, netherite
$treasure = @('minecraft:gold_block','minecraft:diamond_block','minecraft:emerald_block','minecraft:netherite_block','minecraft:amethyst_block','minecraft:lapis_block')
$i = 0; foreach ($x in 12, 15, 18) { foreach ($z in 3, 7) { Put $x 7 $z 'minecraft:quartz_pillar'; Put $x 8 $z $treasure[$i]; $i++ } }
Fill 11 7 1 19 7 9 'minecraft:red_carpet' 'replace minecraft:air'

# --- Roof terrace: glass railing, lanterns, a hot tub and a skylight
Fill 0 13 0 20 13 0 'minecraft:glass_pane'; Fill 0 13 14 20 13 14 'minecraft:glass_pane'; Fill 0 13 0 0 13 14 'minecraft:glass_pane'; Fill 20 13 0 20 13 14 'minecraft:glass_pane'
foreach ($c in @(@(0,0),@(20,0),@(0,14),@(20,14))) { Put $c[0] 14 $c[1] 'minecraft:lantern' }
Fill 13 13 9 17 13 12 'minecraft:prismarine_bricks'; Fill 14 13 10 16 13 11 'minecraft:water'   # on the roof, so it can't leak inside
Fill 4 12 5 8 12 9 'minecraft:glass'

# --- Pool and patio (south)
Fill 1 -1 15 19 -1 23 'minecraft:smooth_quartz'
Fill 3 -4 16 17 -1 21 'minecraft:prismarine_bricks'
Fill 4 -3 17 16 -1 20 'minecraft:water'
foreach ($x in 6, 10, 14) { Put $x -4 18 'minecraft:sea_lantern'; Put $x -4 19 'minecraft:sea_lantern' }
foreach ($x in 2, 18) { foreach ($z in 15, 23) { Put $x 0 $z 'minecraft:gold_block'; Put $x 1 $z 'minecraft:lantern' } }

# --- Garden: hedges and flowers along the front
Fill -9 0 -3 -2 0 -3 'minecraft:azalea_leaves[persistent=true]'; Fill -9 0 17 -2 0 17 'minecraft:azalea_leaves[persistent=true]'
$flowers = @('minecraft:allium','minecraft:pink_tulip','minecraft:cornflower','minecraft:oxeye_daisy','minecraft:red_tulip','minecraft:lily_of_the_valley')
for ($x = -9; $x -le -2; $x++) { Put $x 0 4 $flowers[($x + 9) % 6]; Put $x 0 10 $flowers[($x + 12) % 6] }
# fountain in the front garden
Fill -7 0 0 -5 0 2 'minecraft:quartz_bricks'; Put -6 0 1 'minecraft:water'; foreach ($c in @(@(-7,0),@(-5,0),@(-7,2),@(-5,2))) { Put $c[0] 1 $c[1] 'minecraft:end_rod' }

if ($DryRun) { $cmds; "$($cmds.Count) commands"; return }
$batch = 25
for ($i = 0; $i -lt $cmds.Count; $i += $batch) {
  $part = $cmds[$i..([math]::Min($i + $batch, $cmds.Count) - 1)]
  node $cli cmd @part 2>&1 | Select-String -Pattern 'Could not|Unknown|Incorrect|Expected|Invalid|too many|No blocks|exception' -CaseSensitive:$false | ForEach-Object { "! $_" }
}
"$($cmds.Count) commands sent"
