package dev.w0rd3r.axon

import kotlinx.coroutines.*
import java.net.*
import org.junit.*
import org.junit.Assert.*

class StudioTest {
    @Test fun listContracts(){
        assertEquals(listOf("a","b"),modelIds("""{"data":[{"id":"b"},{"id":"a"},{"id":"b"}]}"""))
        assertEquals(listOf("qwen"),modelIds("""{"models":[{"model":"qwen"}]}"""))
        assertEquals(listOf("orca"),modelIds("""[{"name":"orca"}]"""))
        assertEquals(listOf("x"),modelIds("""{"data":{"models":["x"]}}"""))
        assertThrows(IllegalArgumentException::class.java){modelIds("[]")}
        assertEquals("claude",providerFor("anthropic/claude-sonnet"))
        assertEquals("deepseek",providerFor("deepseek/deepseek-chat"))
        assertNull(providerFor("custom"))
    }
    @Test fun codeRoundTrip(){
        val ip=InetAddress.getByName("192.168.10.24")
        val key=ByteArray(12){it.toByte()}
        val code=roomCode(ip,53210,key)
        assertEquals(24,code.length)
        val (address,port,pin)=decodeRoom(code.chunked(6).joinToString(" "))
        assertEquals(ip,address)
        assertEquals(53210,port)
        assertArrayEquals(key,pin)
        assertThrows(IllegalArgumentException::class.java){decodeRoom("no")}
        assertThrows(IllegalArgumentException::class.java){roomCode(InetAddress.getByName("203.0.113.1"),9000,key)}
    }
    @Test fun privateRoom(){
        Assume.assumeTrue(NetworkInterface.getNetworkInterfaces().toList().any{n->n.isUp && !n.isLoopback && n.inetAddresses.toList().any{it is Inet4Address && it.isSiteLocalAddress}})
        runBlocking {
            val a=PairRoom(Dispatchers.Default)
            val b=PairRoom(Dispatchers.Default)
            val code=CompletableDeferred<String>()
            val digitsA=CompletableDeferred<String>()
            val digitsB=CompletableDeferred<String>()
            val fromA=CompletableDeferred<String>()
            val fromB=CompletableDeferred<String>()
            val host=launch{runCatching{a.run(true,"","py",{code.complete(it)},{digitsA.complete(it)},{a.loaded.complete(Unit)},{fromB.complete(it)})}.onFailure{if(!a.stopped && !b.stopped)throw it}}
            val guest=launch{runCatching{b.run(false,code.await(),"txt",{},{digitsB.complete(it)},{b.loaded.complete(Unit)},{fromA.complete(it)})}.onFailure{if(!a.stopped && !b.stopped)throw it}}
            try{
                withTimeout(15000){
                    assertEquals(digitsA.await(),digitsB.await())
                    assertFalse(b.loaded.isCompleted)
                    a.allow.complete(true)
                    b.loaded.await()
                    a.send("Dhello");b.send("Ccursor")
                    assertEquals("Dhello",fromA.await())
                    assertEquals("Ccursor",fromB.await())
                }
            }finally{a.end();b.end();host.cancel();guest.cancel()}
        }
    }
}
