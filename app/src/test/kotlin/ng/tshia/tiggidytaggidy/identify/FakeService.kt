package ng.tshia.tiggidytaggidy.identify

import java.io.IOException
import ng.tshia.tiggidytaggidy.lyrics.HttpReply

/** A connection that answers from a list and notes each request and when it was sent. */
class FakeService(vararg replies: Any) : ServiceHttp {
    private val replies = replies.toMutableList()
    val requests = mutableListOf<ServiceRequest>()
    val times = mutableListOf<Long>()
    var clock: () -> Long = { 0L }

    override fun send(request: ServiceRequest): HttpReply {
        requests += request
        times += clock()
        val next = replies.removeAt(0)
        if (next is IOException) throw next
        return next as HttpReply
    }
}

/** A clock that moves only when the code under test sleeps. */
class TestClock(var now: Long = 10_000L) {
    val sleeps = mutableListOf<Long>()
    val sleep: (Long) -> Unit = { ms ->
        sleeps += ms
        now += ms
    }

    fun pacer(gapMs: Long) = Pacer(gapMs, { now }, sleep)
}
