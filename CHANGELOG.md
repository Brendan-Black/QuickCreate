# Changelog

## 0.4.0

`/qc village [plains|desert|savanna|snowy|taiga]`: a whole village around where it's run, as Minecraft lays them out, fitted to the
land as it is: levelled under its houses, eased around them, trees felled. Nothing built is replaced. When there's no room for
one it fails, saying why. `/qc undo` takes it back, villagers and all.

`/qc` works for the owner of a single-player world with cheats off, `@a` and the like included. LAN guests, and everyone on a
dedicated server, still need to be operators.

## 0.3.0

`/qc undo`: takes back the newest tree or build, block entities and the mobs it brought included, and again for the
one before, up to the last 5 on the server. Remembered in memory, until the server restarts.

Nothing QuickCreate does on a tick can crash the server any more: a fountain, tree, build or undo that throws is
stopped and logged, and the rest carry on. Before, one bad mob or block crashed the server, and again on every tick.

Builds let go of the chunks they force-loaded when the server stops mid-build, and a server that died mid-build lets
them go when it starts again; before, they stayed force-loaded for good. Chunks players force-loaded are left alone.

The tree no longer spills a chest it grows through: it replaces blocks as /fill does, and undo puts the chest back.

The cherry house force-loads all its ground: its front path ran 4 blocks past it. The blueprints' function files are in
the repository at last; `.gitignore` had kept them out.

## 0.2.0

`/qc tree [pos]`: the monstrous tree, built a slice a tick.

`/qc build palace|cherry_house|mansion [pos]`: blueprints of the palace, the cherry house and the mansion, built 25
commands a tick.

## 0.1.0

The first release: `/qc spawn`, `/qc fountain`, `/qc pets`, `/qc immortal` and `/qc heal`, on the server only
(`side=server`, so it needs Graft 0.1.1 or later).
