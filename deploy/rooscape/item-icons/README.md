# Rooscape: item icons drawn with their textures

Upstream's item icons (server/data/academy/sprites/item, exported by research/orb/renderer/src/academy/Export.ts)
paint every textured surface in the texture's average colour: the fire cape is a plain orange shape. The website, the
wiki and Rooscape's Discord messages (/icon/item/<id>.png) show these files.

RooscapeItemIcons.java draws an item's icon with the game client's own code (Inv.renderObjectSprite) from a built game
cache on disk, textures loaded, once with and once without them, and writes the icons the textures change. Those
files, cut to the 32 by 32 cell the others have, replace upstream's: redrawn.json lists each with its sha256
(deploy/test_rooscape_itemicons.py). Every other icon is upstream's file untouched.

Some textures are made with random noise, so two runs give icons that differ in a few pixels: a run replaces files
only for items redrawn.json does not list yet, or when asked.

## Running it again (after an update that adds items)

    cd client && mvn -q -B package -DskipTests
    CP="target/classes:$(ls lib/*.jar | tr '\n' ':')"
    javac -cp "$CP" -d /tmp/icons-classes ../deploy/rooscape/item-icons/RooscapeItemIcons.java
    java -Djava.awt.headless=true -cp "$CP:/tmp/icons-classes" rt4.RooscapeItemIcons <built cache folder> <out folder>

The built cache is the running world's, /home/rooscape/osrs-academy/current-express/server/data/cache on toddserver
(main_file_cache.dat2 and idx7, idx8, idx9, idx19, idx26, idx255); the tree's server/tools/cache/base holds only the
first 15,665 items. The out folder gets a 36 by 32 PNG for each item whose icon the textures change: crop the left 32
columns, copy over sprites/item/<id>.png where that file exists, and add the file's sha256 to redrawn.json.
