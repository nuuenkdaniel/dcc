package online.captnuu.dcc

import org.junit.Assert.*
import org.junit.Test
import kotlinx.coroutines.runBlocking

class HermesArchiveTest {
    private class Memory:SessionStorage {
        var raw:String?=null
        override fun read()=raw
        override fun write(value:String){raw=value}
        override fun clear(){raw=null}
    }

    private fun turn(index:Int): List<HermesChatEntry> {
        val id="message-"+index.toString().padStart(10,'0')
        fun message(prefix:String,role:String,kind:String)=HermesChatEntry(
            "$prefix:$id",id,id,role,kind,"$prefix $index",1L,true)
        return listOf(message("chat-user","user","user"),message("reply","assistant","reply"),
            message("tools","assistant","reply"),message("sync","assistant","reply"))
    }

    @Test fun historySurvivesRecreationAndExpiryWithoutEnteringRecovery() = runBlocking {
        val owner="a".repeat(64)
        val stores=mutableMapOf<String,Memory>()
        fun store(key:String)=stores.getOrPut(key){Memory()}
        val saved=HermesArchive(store(owner)).merge(emptyList(),(1..105).flatMap(::turn))
        assertEquals(200,saved.size)
        assertEquals("chat-user 6",saved.first().text)
        val controller=HermesConversationController(this,{Memory()},{error("unexpected call")},archiveStorageFor=::store)
        controller.bind(owner)
        controller.availability(true,1,1,1)
        val state=controller.state.value
        assertTrue(state.timeline.isEmpty())
        assertEquals(saved,transcript(state.copy(timeline=turn(105))))
        controller.bind("b".repeat(64))
        assertTrue(controller.state.value.archive.isEmpty())
        controller.bind(owner)
        controller.newConversation()
        assertTrue(controller.state.value.archive.isEmpty())
        assertNull(store(owner).raw)
        controller.unbind()
    }
}
