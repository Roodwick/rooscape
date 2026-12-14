package academy.cache

import io.netty.buffer.ByteBufUtil
import io.netty.buffer.Unpooled
import java.nio.file.Path

/**
 * Rooscape: 530's quest list (interface 274) keeps hidden rows for its holiday events, and two scripts that paint one
 * of them green whatever the player has done: script 398 paints 274:7 and script 399 paints 274:10. The list's
 * colouring script (7) calls both after it has coloured every row, and so do the holiday rows' own mouse-leave
 * scripts (396, 397). [QUEST_ROWS] puts The Tale of the Muspah on 274:7 and The Curse of Arrav on 274:10, so both
 * read as completed until the mouse leaves their name. Each script here becomes a bare return: the rows keep the
 * colour script 5 gives them from the quest's own varbit, as every other row does.
 *
 * A script that is neither 530's own nor already a bare return stops the tool: someone changed it, and this step
 * must be looked at again. A row that no quest of [QUEST_ROWS] uses is left alone.
 */
val ROOSCAPE_HOLIDAY_GREEN = mapOf(398 to 7, 399 to 10)

private const val ROOSCAPE_QUEST_LIST = 274
private const val ROOSCAPE_GREEN = 65280
private const val ROOSCAPE_PUSH_INT = 0
private const val ROOSCAPE_IF_SETCOLOUR = 2101
private const val ROOSCAPE_RETURN = 21

fun editRooscapeQuestList(root: Path, dryRun: Boolean) {
    openCache(root).use { cache ->
        for ((script, component) in ROOSCAPE_HOLIDAY_GREEN) {
            if (QUEST_ROWS.none { it.component == component }) {
                println("clientscript $script: 274:$component is no quest's row (left alone)")
                continue
            }
            val have = cache.read(SCRIPTS, script, 0).let { try { ByteBufUtil.getBytes(it) } finally { it.release() } }
            val cs = Cs2(have)
            if (cs.ops.size == 1 && cs.ops[0] == ROOSCAPE_RETURN) {
                println("clientscript $script: a bare return (unchanged)")
                continue
            }
            val row = (ROOSCAPE_QUEST_LIST shl 16) or component
            check(cs.ops == listOf(ROOSCAPE_PUSH_INT, ROOSCAPE_PUSH_INT, ROOSCAPE_IF_SETCOLOUR, ROOSCAPE_RETURN, ROOSCAPE_RETURN) &&
                cs.operands[0] == ROOSCAPE_GREEN && cs.operands[1] == row) {
                "clientscript $script isn't 530's green for 274:$component any more: ${cs.ops} ${cs.operands}"
            }
            cs.ops.clear()
            cs.operands.clear()
            cs.ops.add(ROOSCAPE_RETURN)
            cs.operands.add(0)
            val bytes = cs.encode()
            check(Cs2(bytes).let { it.ops.size == 1 && it.ops[0] == ROOSCAPE_RETURN }) { "clientscript $script: encoding" }
            println("clientscript $script: no longer paints 274:$component green")
            if (!dryRun) cache.write(SCRIPTS, script, 0, Unpooled.wrappedBuffer(bytes))
        }
    }
}
