package online.captnuu.dcc

import org.json.*
import org.junit.Assert.*
import org.junit.Test

class MailPagesTest {
    private fun page(range:IntProgression,next:String?=null)=JSONObject().put("nextCursor",next?:JSONObject.NULL)
        .put("messages",JSONArray(range.map{JSONObject().put("data",JSONObject().put("id",it.toString())
            .put("receivedAt",java.time.Instant.ofEpochSecond(it.toLong()).toString()))}))
    @Test fun refreshAndFeedback(){
        val old=page(120 downTo 1,"older")
        val fresh=page(121 downTo 22,"new")
        fresh.getJSONArray("messages").remove(2)
        val merged=mergeMail(old,fresh).markMail("2",true)
        val rows=merged.getJSONArray("messages").objects()
        assertEquals(120,rows.size)
        assertEquals("121",rows.first().mailId)
        assertEquals("2",rows.single{it.optBoolean("override")}.mailId)
        assertFalse(rows.any{it.mailId=="119"})
        assertEquals("older",merged.getString("nextCursor"))
    }
    @Test fun gapThenComplete(){
        val gap=mergeMail(page(120 downTo 1),page(250 downTo 151,"fill"))
        assertEquals("fill",gap.getString("nextCursor"))
        assertEquals(220,gap.getJSONArray("messages").length())
        assertEquals(250,mergeMail(gap,page(150 downTo 51,"next"),true).getJSONArray("messages").length())
        assertEquals(1,mergeMail(gap,page(1..1)).getJSONArray("messages").length())
    }
}
