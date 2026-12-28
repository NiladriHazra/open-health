package dev.watchtracker.data.agent

import dev.watchtracker.domain.buddy.ToolGroup
import org.junit.Assert.*
import org.junit.Test

class ChatRouteTest {
    @Test fun visualsBypassInterviewsAndGoalChanges() {
        val requests = listOf(
            "Draw a chart of my sleep",
            "Sketch a training plan for my goal",
            "Can you plot steps vs my target?",
            "Graph my weight",
            "Make a diagram of my morning routine",
            "Visualise my water intake",
            "Show me bar charts for lunch and dinner",
            "GRAPH the last 7 days",
        )
        for (message in requests) for (done in listOf(true, false)) for (isAtom in listOf(true, false)) {
            assertEquals(message, ChatRoute.VISUAL, chatRoute(message, done, isAtom))
        }
    }

    @Test fun normalActionsAndStructuredAnswersKeepTheirExistingRoutes() {
        assertEquals(ChatRoute.AGENT, chatRoute("Log my coffee", false, true))
        assertEquals(ChatRoute.AGENT, chatRoute("I had a sandwich", false, true))
        assertEquals(ChatRoute.AGENT, chatRoute("Show me my goal", true, true))
        assertEquals(ChatRoute.AGENT, chatRoute("How did I sleep?", true, true))
        assertEquals(ChatRoute.AGENT, chatRoute("Set a goal", false, false))
        assertEquals(ChatRoute.INTERVIEW, chatRoute("Three days a week", false, true))
        assertEquals(ChatRoute.INTERVIEW, chatRoute("Make the target easier", true, true))
        assertEquals(ChatRoute.INTERVIEW, chatRoute("I enjoy photography", false, true))
    }

    @Test fun visualsAllowOnlyPermittedReadsEvenIfTheModelAsksForOtherTools() {
        val all = ToolGroup.entries.flatMap { it.tools }.toSet() +
            setOf("create_routine", "ask_buddy", "future_write_tool")
        val allowed = replyTools(all, visualOnly = true, canDelegate = true)
        assertEquals(setOf("list_food", "list_intake", "list_medicines", "get_metrics"), allowed)
        assertEquals(setOf("get_metrics"), replyTools(ToolGroup.DATA.tools, true, false))
        assertTrue(replyTools(emptySet(), true, true).isEmpty())
    }

    @Test fun ordinaryToolsStayScopedToEnabledGroupsAndDelegationDepth() {
        val enabled = ToolGroup.FOOD.tools
        val direct = replyTools(enabled, visualOnly = false, canDelegate = true)
        assertTrue(direct.containsAll(enabled))
        assertTrue("create_routine" in direct)
        assertTrue("ask_buddy" in direct)
        assertFalse("update_profile" in direct)
        assertEquals(direct - "ask_buddy", replyTools(enabled, visualOnly = false, canDelegate = false))
    }
}
