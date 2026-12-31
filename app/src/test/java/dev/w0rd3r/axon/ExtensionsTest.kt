package dev.w0rd3r.axon

import java.io.File
import org.junit.*
import org.junit.rules.TemporaryFolder
import org.junit.Assert.*

class ExtensionsTest {
    @get:Rule val folder=TemporaryFolder()
    private val assets=File("src/main/assets")
    private val example get()=File(assets,"example.axon.json").readText()

    @Test fun bundled(){
        val plugins=File(assets,"extensions").listFiles()!!.map{parsePlugin(it.readText(),true)}
        assertTrue(plugins.any { it.snippets.any { sn -> sn.getString("label")=="print" && sn.getString("ext")=="py" } })
        assertEquals(9,plugins.map{it.id}.distinct().size)
        assertEquals(15,plugins.sumOf{it.commands.size})
        val custom=parsePlugin(example)
        assertEquals("my.slug",custom.id)
        assertEquals("selection",parsePlugin(custom.json).commands.single().scope)
        assertEquals(1,custom.snippets.size)
    }

    @Test fun oldPacks(){
        val plugin=parsePlugin("""[{"ext":"kt","label":"h","body":"hello"}]""")
        assertTrue(plugin.id.startsWith("legacy."))
        assertTrue(plugin.commands.isEmpty())
        assertEquals(plugin.id,parsePlugin(plugin.json).id)
    }

    @Test fun invalid(){
        for(bad in listOf("axon.tasks","bad/name","A","../x","a..b")){
            assertThrows(IllegalArgumentException::class.java){parsePlugin(example.replace("my.slug",bad))}
        }
        for(bad in listOf(example.replace("selection","system"),example+"more","[]",
            example.replace("\"id\"","\"install\""), "x".repeat(LIMIT_EXTENSION+1))){
            assertThrows(IllegalArgumentException::class.java){parsePlugin(bad)}
        }
    }

    @Test fun untouchedDemo(){
        val db=Projects(folder.root)
        db.create("Orbit",samples)
        assertTrue(db.retireDemo())
        assertTrue(db.projects().isEmpty())
        assertFalse(db.retireDemo())
        assertFalse(starters.getValue("Web").values.any{it.contains("Orbit")})
    }

    @Test fun preserveUserFiles(){
        val db=Projects(folder.root)
        val orbit=db.create("Orbit",samples)
        orbit.child("style.css").writeSource("p {color: red}")
        assertFalse(db.retireDemo())
        orbit.child("style.css").writeSource(samples.getValue("style.css"))
        orbit.child(".env").writeSource("hello")
        assertFalse(db.retireDemo())
        assertEquals("hello",db.projects().single().child(".env").sourceText())
    }
}
