# Rooscape: item icons drawn with their textures

Upstream's export painted every textured surface in the texture's average colour (the fire cape a plain orange
shape). Rooscape redrew those icons with the game client's own code; upstream took that change (6bf8688de, "Item icons
drawn with their textures", from Rooscape, 2026-12-15) and now draws textured faces itself, so its own 79 icons stand.
Rooscape keeps only the four Splat icons (13247-13250), which upstream left flat because its renderer does not read
their recolour palette.

RooscapeItemIcons.java draws an item's icon with the game client's own code (Inv.renderObjectSprite) from a built game
cache on disk, textures loaded, once with and once without them, and writes the icons the textures change. Rooscape's
files, cut to the 32 by 32 cell the others have, are listed with their sha256 in redrawn.json
(deploy/test_rooscape_itemicons.py, which also checks the fire capes are not flat again).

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
