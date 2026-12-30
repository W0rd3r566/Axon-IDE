package dev.w0rd3r.axon
import java.io.*
import java.util.zip.*
import org.junit.*
import org.junit.rules.TemporaryFolder
import org.junit.Assert.*

class ProjectTest{
    @get:Rule val folder=TemporaryFolder()
    @Test fun paths(){
        for(bad in listOf("../a","../","/abs","a/../../b","a\\b",".git/pass","foo//a",".")){
            assertThrows(IllegalArgumentException::class.java){folder.root.child(bad)}
        }
    }
    @Test fun archive(){
        val p=Projects(folder.root)
        val a=p.create("A",samples+mapOf("sub/файл.txt" to "Привет"))
        val zip=ByteArrayOutputStream().also{a.archive(it)}
        val b=p.unpack("A",zip.toByteArray().inputStream())
        assertNotEquals(a,b)
        assertEquals(a.paths(),b.paths())
        for(f in a.paths())assertEquals(a.child(f).readText(),b.child(f).readText())
        b.child("index.html").writeSource("100")
        assertEquals("100",consoleCommand(b,"cat index.html"))
    }
    @Test fun archiveEscape(){
        val p=Projects(folder.root)
        val out=ByteArrayOutputStream()
        ZipOutputStream(out).use{it.putNextEntry(ZipEntry("../outside"));it.write(123)}
        assertThrows(IllegalArgumentException::class.java){p.unpack("oops",out.toByteArray().inputStream())}
        assertTrue(folder.root.listFiles()!!.isEmpty())
    }
    @Test fun snippetsAndRelease(){
        assertEquals(1,snippets("""[{"label":"log","ext":"js","body":"console.log(1)"}]""").length())
        assertThrows(IllegalArgumentException::class.java){snippets("[]")}
        assertEquals(100,versionCodeOf("v0.1.0"))
        assertEquals(12345,versionCodeOf("v1.23.45"))
        for(v in listOf("0.1.0","v1.2.3-beta","v1.100.1","v1.02.3"))
            assertThrows(IllegalArgumentException::class.java){versionCodeOf(v)}
    }
}
