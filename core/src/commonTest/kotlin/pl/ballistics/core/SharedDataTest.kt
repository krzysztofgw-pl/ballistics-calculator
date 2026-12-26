package pl.ballistics.core

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlin.test.Test
import kotlin.test.assertEquals

class SharedDataTest {
    private fun o(text: String) = Json.parseToJsonElement(text) as JsonObject

    // The cloud copy, with a field the web version does not know (androidOnly) on a rifle and in the settings.
    private val base = o("""{"version":2,"modifiedAt":1,"weapons":[{"id":"w1","name":"A","androidOnly":"keep"},{"id":"w2","name":"B"}],"ammo":[{"id":"a1","name":"L"}],"ui":{"theme":"DARK","mapStyle":"SAT"},"extra":5}""")
    // How the web version reads it: the unknown fields are gone.
    private val baseline = o("""{"version":2,"modifiedAt":1,"weapons":[{"id":"w1","name":"A"},{"id":"w2","name":"B"}],"ammo":[{"id":"a1","name":"L"}],"ui":{"theme":"DARK"}}""")

    @Test fun onlyWhatChangedHereIsWrittenOverTheBase() {
        val mine = o("""{"version":2,"modifiedAt":9,"weapons":[{"id":"w1","name":"A2"},{"id":"w3","name":"New"}],"ammo":[{"id":"a1","name":"L"}],"ui":{"theme":"LIGHT"}}""")
        val out = SharedData.merge(base, baseline, mine)
        assertEquals(
            o("""{"version":2,"modifiedAt":9,"weapons":[{"id":"w1","name":"A2","androidOnly":"keep"},{"id":"w3","name":"New"}],"ammo":[{"id":"a1","name":"L"}],"ui":{"theme":"LIGHT","mapStyle":"SAT"},"extra":5}"""),
            out,
        )
    }

    @Test fun withoutABaseTheCopyGoesAsItIs() {
        assertEquals(baseline, SharedData.merge(null, null, baseline))
    }

    @Test fun localPartIsNotShared() {
        assertEquals(o("""{"weapons":[]}"""), SharedData.shared(o("""{"weapons":[],"conditions":{},"targets":[],"activeWeaponId":"w1","activeTargetId":null}""")))
    }

    @Test fun firstMergeKeepsAndroidFieldsOfProfilesFromThisDevice() {
        val cloud = o("""{"weapons":[{"id":"w9","name":"Cloud"}],"ammo":[]}""")
        val out = SharedData.firstMergeBase(cloud, base, setOf("w9", "w1"), emptySet())
        assertEquals(o("""{"weapons":[{"id":"w9","name":"Cloud"},{"id":"w1","name":"A","androidOnly":"keep"}],"ammo":[]}"""), out)
    }
}
