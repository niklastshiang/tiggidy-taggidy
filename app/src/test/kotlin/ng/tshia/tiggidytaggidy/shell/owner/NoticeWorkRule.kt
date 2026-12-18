package ng.tshia.tiggidytaggidy.shell.owner

import org.junit.rules.ExternalResource

/**
 * Waits for the notice's background work (`NoticeWork`) after a test and its own rules ended, so
 * that a test that started `MainActivity` leaves nothing running behind it. Put it outermost:
 * `RuleChain.outerRule(NoticeWorkRule()).around(compose)`.
 */
class NoticeWorkRule : ExternalResource() {
    override fun after() {
        NoticeWork.idle()
        GrantWorks.idle()
    }
}
