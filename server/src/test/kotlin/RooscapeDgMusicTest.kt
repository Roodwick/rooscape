import content.minigame.dungeoneering.Boss
import content.minigame.dungeoneering.RooscapeDgMusic
import content.minigame.dungeoneering.RooscapeDgMusic.Mood
import content.minigame.dungeoneering.Theme
import core.game.node.entity.player.link.music.MusicPlayer
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File
import kotlin.random.Random

/**
 * Rooscape: Daemonheim's music (RooscapeDgMusic; the cache tool's RooscapeDgMusic.kt puts the tracks in the cache). Every
 * theme has its ten battle and sixteen calm tracks and every boss its own, all of them exported to the cache tool's
 * rs634/music; the music tab's three new varps are the server's; the floor starts the music, the end screen ends it.
 */
class RooscapeDgMusicTest {
    private val repo = generateSequence(File("").absoluteFile) { it.parentFile }.first { File(it, "server/tools/cache").isDirectory }
    private val exported = File(repo, "server/tools/cache/rs634/music/song").list()!!.map { it.removeSuffix(".dat").toInt() }.toSet()

    @Test fun every_theme_has_its_ten_battle_and_sixteen_calm_tracks() {
        for (t in Theme.values()) {
            assertEquals(10, RooscapeDgMusic.BATTLE.getValue(t).toSet().size, "$t battle")
            assertEquals(16, RooscapeDgMusic.CALM.getValue(t).toSet().size, "$t calm")
        }
        val all = RooscapeDgMusic.BATTLE.values.flatMap { it.toList() } + RooscapeDgMusic.CALM.values.flatMap { it.toList() } + RooscapeDgMusic.BOSS.values
        assertEquals(all.size, all.toSet().size, "a track in two sets")
    }

    @Test fun every_boss_has_its_track() = assertEquals(Boss.values().toSet(), RooscapeDgMusic.BOSS.keys)

    @Test fun every_track_is_exported_for_the_cache() {
        val all = RooscapeDgMusic.BATTLE.values.flatMap { it.toList() } + RooscapeDgMusic.CALM.values.flatMap { it.toList() } +
            RooscapeDgMusic.BOSS.values + RooscapeDgMusic.DUNGEON_DEFEATED + RooscapeDgMusic.BORN_TO_DO_THIS
        assertEquals(emptyList<Int>(), all.filter { it !in exported })
    }

    @Test fun a_new_track_of_the_set_follows_the_last() {
        val rnd = Random(7)
        repeat(200) {
            val last = RooscapeDgMusic.BATTLE.getValue(Theme.OCCULT).random(rnd)
            val next = RooscapeDgMusic.pick(Theme.OCCULT, Mood.BATTLE, null, rnd, not = last)
            assertNotEquals(last, next); assertTrue(next in RooscapeDgMusic.BATTLE.getValue(Theme.OCCULT))
        }
        assertEquals(891, RooscapeDgMusic.pick(Theme.OCCULT, Mood.BOSS, Boss.GRAVECREEPER, rnd))
    }

    @Test fun calm_tracks_are_named_as_the_unlisted_list_names_them() {
        assertEquals("Glacial I", RooscapeDgMusic.name(Theme.FROZEN, 836))
        assertEquals("Twisted XVI", RooscapeDgMusic.name(Theme.WARPED, 910))
        assertEquals("Occlude IX", RooscapeDgMusic.name(Theme.OCCULT, 871))
    }

    @Test fun the_music_tab_varps_are_the_servers() {
        val ids = MusicPlayer::class.java.getDeclaredField("CONFIG_IDS").apply { isAccessible = true }.get(null) as IntArray
        assertEquals(listOf(3910, 3911, 3912), ids.takeLast(3))
        val tool = File(repo, "server/tools/cache/src/RooscapeDgMusic.kt").readText()
        assertTrue("val VARPS = listOf(3910, 3911, 3912)" in tool, "the cache tool's VARPS")
    }

    @Test fun daemonheims_surface_plays_born_to_do_this() {
        // Toddwick 2026-12-17: the surface had no music in 2010 (its tracks are 2012's); it plays Born to Do This
        val regions = org.json.simple.parser.JSONParser().parse(File(repo, "server/data/configs/music_regions.json").readText()) as org.json.simple.JSONArray
        val surface = regions.map { it as org.json.simple.JSONObject }.filter { it["region"].toString().toInt() in listOf(13625, 13626, 13627, 13881, 13882, 13883, 14137, 14138) }
        assertEquals(8, surface.size)
        assertTrue(surface.all { it["id"].toString().toInt() == RooscapeDgMusic.BORN_TO_DO_THIS })
    }

    @Test fun the_floor_starts_the_music_and_the_end_screen_ends_it() {
        val src = File(repo, "server/src/main/content/minigame/dungeoneering")
        assertTrue("RooscapeDgMusic.start(this)" in File(src, "Dungeon.kt").readText())
        assertTrue("RooscapeDgMusic.left(p)" in File(src, "Dungeon.kt").readText())
        assertTrue("RooscapeDgMusic.ended(p)" in File(src, "EndScreen.kt").readText())
        assertTrue("editDgMusic(root, dryRun)" in File(repo, "server/tools/cache/src/CacheEdit.kt").readText())
    }
}
