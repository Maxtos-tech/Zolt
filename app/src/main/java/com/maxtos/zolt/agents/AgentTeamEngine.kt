package com.maxtos.zolt.agents

import com.maxtos.zolt.AiApiClient
import com.maxtos.zolt.ChatTurn

data class AgentStep(val name: String, val instruction: String)

object AgentTeamEngine {
    val workflow = listOf(
        AgentStep("Manager", "Clarify the objective, identify constraints, and produce a concise execution plan."),
        AgentStep("Researcher", "Identify facts, assumptions, risks, and missing information. Do not invent external research."),
        AgentStep("Developer", "Produce the practical implementation or solution based on the task and previous findings."),
        AgentStep("Security", "Review the proposed result for privacy, security, permission, and misuse risks. Give concrete fixes."),
        AgentStep("Tester", "Create validation steps and check edge cases. Identify anything that cannot be verified."),
        AgentStep("Documentation", "Prepare a clear final response with the result, limitations, and next steps.")
    )

    suspend fun run(
        task: String,
        endpoint: String,
        model: String,
        apiKey: String,
        onProgress: (String) -> Unit
    ): String {
        require(task.isNotBlank()) { "Enter a task for Agent Teams." }
        val outputs = mutableListOf<String>()
        workflow.forEachIndexed { index, agent ->
            onProgress("${index + 1}/${workflow.size} • ${agent.name}")
            val context = outputs.joinToString("\n\n") { it }.takeLast(12000)
            val prompt = buildString {
                append("You are the ${agent.name} agent in Zolt Agent Teams. ")
                append(agent.instruction)
                append("\n\nUser task:\n")
                append(task)
                if (context.isNotBlank()) {
                    append("\n\nPrevious agent findings:\n")
                    append(context)
                }
                append("\n\nBe accurate. Clearly label assumptions. Do not claim actions or tests were performed unless they actually were.")
            }
            val answer = AiApiClient.send(
                endpoint, model, apiKey,
                listOf(ChatTurn("system", "You are a specialized Zolt task agent."), ChatTurn("user", prompt))
            )
            outputs.add("### ${agent.name}\n$answer")
        }
        onProgress("Complete")
        return outputs.joinToString("\n\n")
    }
}
