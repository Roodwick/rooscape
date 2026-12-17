package content.minigame.dungeoneering

import kotlin.random.Random

/**
 * Rooscape (Toddwick, 2026-12-17): one key at most lies on any room's floor, the start room (the Smuggler's) too.
 * Upstream put a key door's key only in a room reached through no key door, two to a room and more where none was free;
 * with one to a room that ran out on a tenth of large floors' key doors. Where no such room is free, the key may lie
 * behind other key doors (as 2010's floors had keys behind keys), in a keyless room outside the door's own rooms, as
 * long as a party starting with nothing still finds every key and opens every key door. Puzzle keys (the sleeping
 * guards') are their room's own and not floor keys.
 */
object RooscapeDgKeys {
    /** A keyless room for the key of a door into [door] behind other key doors, the floor kept solvable; null if none. */
    @JvmStatic fun behindKeys(door: Int, rooms: List<Int>, parent: IntArray, doors: Map<Int, Door>, rnd: Random): Int? {
        fun under(r: Int, top: Int): Boolean { var c = r; while (c >= 0) { if (c == top) return true; c = parent[c] }; return false }
        val taken = doors.values.filterIsInstance<Door.Key>().map { it.keyRoom }.toSet()
        val ok = rooms.filter { it !in taken && !under(it, door) && solvable(rooms, parent, doors + (door to Door.Key(0, 0, it))) }
        return if (ok.isEmpty()) null else ok[rnd.nextInt(ok.size)]
    }

    /** Whether a party with no keys, from the root, finds every key and opens every key door of [doors] (no skill doors yet). */
    @JvmStatic fun solvable(rooms: List<Int>, parent: IntArray, doors: Map<Int, Door>): Boolean {
        val keyDoors = doors.filterValues { it is Door.Key }.mapValues { it.value as Door.Key }
        val reached = HashSet(rooms.filter { parent[it] < 0 })
        var grew = true
        while (grew) {
            grew = false
            for (room in rooms) if (room !in reached && parent[room] in reached) {
                val d = doors[room]
                if (d is Door.Skill) continue
                if (d is Door.Key && d.keyRoom !in reached) continue
                reached += room; grew = true
            }
        }
        return keyDoors.keys.all { it in reached }
    }
}
